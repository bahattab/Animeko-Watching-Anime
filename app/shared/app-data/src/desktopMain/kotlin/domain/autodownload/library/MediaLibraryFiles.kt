/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.library

import androidx.datastore.core.DataStore
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * 在媒体库目录 [root] 里创建, 替换和删除文件. 只改动 [records] 中有记录并且没有被别人修改的文件.
 *
 * 新文件先写到目标旁边的临时文件再改名, 因此媒体服务器看不到不完整的文件.
 */
internal class MediaLibraryFiles(
    root: Path,
    private val records: DataStore<MediaLibraryRecords>,
    private val createLink: (link: Path, existing: Path) -> Unit = { link, existing -> Files.createLink(link, existing) },
) {
    private val root: Path = root.toAbsolutePath().normalize()

    /**
     * @throws IllegalArgumentException 结果不在 [root] 内
     */
    fun resolve(vararg names: String): Path {
        val path = names.fold(root) { parent, name -> parent.resolve(name) }.normalize()
        require(path.startsWith(root) && path.nameCount == root.nameCount + names.size) { "Target escapes the library" }
        return path
    }

    /**
     * 让 [target] 成为 [source] 的硬链接, 不支持时成为副本.
     */
    suspend fun place(
        source: Path,
        target: Path,
        subjectId: Int,
        episodeId: Int,
        releaseId: String,
    ): MediaLibraryExportStatus {
        val sourceState = stateOf(source)
        val record = MediaLibraryRecord(sourceState, sourceState, subjectId, episodeId, releaseId)
        if (exists(target)) {
            val old = ownedRecord(target)
            if (old == null) {
                // 用户自己放入的同一文件. 复制时保留修改时间, 因此也能认出应用丢失记录前创建的副本
                val isSame = Files.isSameFile(source, target) ||
                        (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) && stateOf(target) == sourceState)
                return if (isSame) MediaLibraryExportStatus.ALREADY_THERE else MediaLibraryExportStatus.CONFLICT
            }
            if (old.subjectId != subjectId || old.episodeId != episodeId) return MediaLibraryExportStatus.CONFLICT
            if (old.source == sourceState || Files.isSameFile(source, target)) {
                if (old.releaseId != releaseId) save(target, old.copy(source = sourceState, releaseId = releaseId))
                return MediaLibraryExportStatus.ALREADY_THERE
            }
        }
        return if (write(target) { temp -> linkOrCopy(source, temp) }) {
            save(target, record.copy(target = stateOf(target)))
            MediaLibraryExportStatus.ADDED
        } else {
            MediaLibraryExportStatus.CONFLICT
        }
    }

    /**
     * 写入应用生成的内容. 已有文件不属于应用, 或者 [canReplace] 返回 `false` 时保持原样.
     */
    suspend fun writeGenerated(
        target: Path,
        content: ByteArray,
        subjectId: Int,
        episodeId: Int?,
        canReplace: (MediaLibraryRecord) -> Boolean = { it.subjectId == subjectId && it.episodeId == episodeId },
    ) {
        if (exists(target)) {
            val old = ownedRecord(target) ?: return
            if (!canReplace(old) || Files.readAllBytes(target).contentEquals(content)) return
        }
        if (write(target) { Files.write(it, content) }) {
            save(target, MediaLibraryRecord(null, stateOf(target), subjectId, episodeId, releaseId = null))
        }
    }

    /**
     * 删除同一集其他下载留下的视频和字幕, 以及位置与 [episodeFile] 不同的 NFO.
     */
    suspend fun removeReplaced(subjectId: Int, episodeId: Int, releaseId: String, episodeFile: (Path) -> Boolean) {
        val replaced = records.data.first().files.filter { (path, record) ->
            record.subjectId == subjectId && record.episodeId == episodeId && Path.of(path).startsWith(root) &&
                    if (record.releaseId == null) !episodeFile(Path.of(path)) else record.releaseId != releaseId
        }
        if (replaced.isEmpty()) return
        for ((path, record) in replaced) {
            val file = Path.of(path)
            if (exists(file) && stateOf(file) == record.target) Files.delete(file)
        }
        records.updateData { it.copy(files = it.files - replaced.keys) }
    }

    fun exists(path: Path): Boolean = Files.exists(path, LinkOption.NOFOLLOW_LINKS)

    /**
     * [target] 由应用创建并且没有被修改时返回它的记录.
     */
    private suspend fun ownedRecord(target: Path): MediaLibraryRecord? =
        records.data.first().files[target.toString()]
            ?.takeIf { Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) && stateOf(target) == it.target }

    private suspend fun save(target: Path, record: MediaLibraryRecord) {
        records.updateData { it.copy(files = it.files + (target.toString() to record)) }
    }

    /**
     * @return `false` 表示写入期间目标位置出现了别人的文件
     */
    private fun write(target: Path, create: (temp: Path) -> Unit): Boolean {
        createParent(target)
        val isReplacing = exists(target)
        val temp = target.resolveSibling(".${target.fileName.toString().hashCode().toUInt().toString(16)}.ani-part")
        try {
            Files.deleteIfExists(temp)
            create(temp)
            if (!isReplacing && exists(target)) return false
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE)
            return true
        } catch (e: FileAlreadyExistsException) {
            return false
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    /**
     * 作品目录可能是指向别处的符号链接, 不能跟随它离开媒体库.
     */
    private fun createParent(target: Path) {
        val parent = target.parent
        val existing = generateSequence(parent) { it.parent }.first { exists(it) }
        if (!existing.toRealPath().startsWith(root.toRealPath())) throw IOException("Target escapes the library")
        Files.createDirectories(parent)
    }

    private fun linkOrCopy(source: Path, temp: Path) {
        val file = source.toRealPath()
        try {
            createLink(temp, file)
        } catch (e: UnsupportedOperationException) {
            copy(file, temp)
        } catch (e: IOException) {
            // 不在同一个磁盘, 或文件系统不支持硬链接
            copy(file, temp)
        }
    }

    private fun copy(source: Path, temp: Path) {
        Files.copy(source, temp, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES)
        if (Files.size(temp) != Files.size(source)) throw IOException("Incomplete copy")
    }

    companion object {
        fun stateOf(path: Path): MediaLibraryFileState =
            MediaLibraryFileState(Files.size(path), Files.getLastModifiedTime(path).toMillis())
    }
}
