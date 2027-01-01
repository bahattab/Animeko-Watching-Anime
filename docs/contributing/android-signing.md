# Android signing / توقيع Android

Android installs an update only when it has the same signer as the installed app. Build runs sign the phone and TV APKs with a throwaway debug key, so `publish-release.yml` signs them again with one permanent key. The key exists only in two repository secrets and in the owner's backup. Builds and pull requests never receive it.

| Secret | Value |
|---|---|
| `ANDROID_SIGNING_KEY` | PKCS #12 key store with exactly one key, encoded as Base64 |
| `ANDROID_SIGNING_PASSWORD` | Password of the key store |

**Keep a backup, and never put the key or the password in the repository, an issue or a chat.** GitHub does not show a secret again. If the key is lost, every user has to uninstall the app before the next update.

## Create the key (Windows PowerShell)

Run this once, on your own computer. It creates the folder `Documents\Animeko-signing` and never replaces an existing key.

```powershell
& {
    $ErrorActionPreference = 'Stop'
    $dir = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'Animeko-signing'
    if (Test-Path $dir) { throw "$dir already exists. Keep using that key." }
    $bytes = New-Object byte[] 24
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    $password = [BitConverter]::ToString($bytes).Replace('-', '').ToLower()
    $rsa = [Security.Cryptography.RSA]::Create(4096)
    $request = New-Object Security.Cryptography.X509Certificates.CertificateRequest('CN=Animeko', $rsa, [Security.Cryptography.HashAlgorithmName]::SHA256, [Security.Cryptography.RSASignaturePadding]::Pkcs1)
    $now = [DateTimeOffset]::UtcNow
    $certificate = $request.CreateSelfSigned($now.AddDays(-1), $now.AddYears(50))
    $pfx = $certificate.Export([Security.Cryptography.X509Certificates.X509ContentType]::Pfx, $password)
    New-Item -ItemType Directory $dir | Out-Null
    [IO.File]::WriteAllBytes((Join-Path $dir 'animeko-signing.p12'), $pfx)
    [IO.File]::WriteAllText((Join-Path $dir 'ANDROID_SIGNING_KEY.txt'), [Convert]::ToBase64String($pfx))
    [IO.File]::WriteAllText((Join-Path $dir 'ANDROID_SIGNING_PASSWORD.txt'), $password)
    Write-Host "Created: $dir"
}
```

Then add both secrets at **Settings → Secrets and variables → Actions → New repository secret**. The name of each text file is the name of the secret, and its content is the value.

## Check

The publish run prints `APK signer (SHA-256)`, and the release notes repeat it. The value must stay the same in every release.

<div dir="rtl">

## بالعربية

لا يثبّت Android التحديث إلا إذا كان توقيعه مطابقًا لتوقيع التطبيق المثبّت. لذلك يوقّع زر النشر ملفي APK للهاتف والتلفاز بمفتاح واحد ثابت، محفوظ في سرّين من أسرار المستودع وفي نسختك الاحتياطية فقط.

1. افتح PowerShell على جهازك، والصق الأمر أعلاه مرة واحدة.
2. افتح مجلد `Animeko-signing` داخل المستندات.
3. أضف السرّين من إعدادات المستودع: اسم كل ملف نصي هو اسم السر، ومحتواه هو القيمة.
4. احفظ نسخة احتياطية من المجلد في مكان خاص. لا ترسل محتواه إلى أحد، ولا تضعه في المستودع.

إذا ضاع المفتاح فسيضطر كل مستخدم إلى حذف التطبيق قبل التحديث التالي.

</div>
