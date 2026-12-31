<#
.SYNOPSIS
  Locate and run Animeko.exe either from a directory or by first unzipping a .zip file.

.DESCRIPTION
  1. If the path is a directory, search that directory for Animeko.exe.
  2. If the path is a .zip file, unzip to extracted_zip, then search for Animeko.exe.
  3. Set ANIMEKO_DESKTOP_TEST_TASK to the second argument and run Animeko.exe.
  4. If Animeko.exe exits non-zero, exit with that code. Otherwise, exit with 0.

.PARAMETER InputPath
  A directory or a .zip file where Animeko.exe is located.

.PARAMETER TestString
  The test identifier to assign to ANIMEKO_DESKTOP_TEST_TASK.

.EXAMPLE
  PS> .\run-ani-test.ps1 "C:\my\dir" "TEST_ABC"

.EXAMPLE
  PS> .\run-ani-test.ps1 "C:\downloads\ani.zip" "TEST_XYZ"
#>

param (
    [Parameter(Mandatory = $true)]
    [string]$InputPath,

    [Parameter(Mandatory = $true)]
    [string]$TestString
)

Write-Host "=== Animeko Test Runner ==="

# --- Step 1: Validate input path ---
if (!(Test-Path -Path $InputPath)) {
    Write-Error "Error: The path '$InputPath' does not exist."
    exit 1
}

# --- Step 2: If directory, search there; if .zip, unzip, then search ---
$aniSearchRoot = ""

if (Test-Path -Path $InputPath -PathType Container) {
    # It's a directory
    Write-Host "Detected a directory. Will search directly in '$InputPath'."
    $aniSearchRoot = $InputPath
}
else {
    # It's a file - check extension
    $extension = [System.IO.Path]::GetExtension($InputPath).ToLower()

    if ($extension -eq ".zip") {
        Write-Host "Detected a .zip file. Will unzip and then search for Animeko.exe."

        # Cleanup old extracted folder
        if (Test-Path "extracted_zip") {
            Write-Host "Removing old 'extracted_zip' folder..."
            Remove-Item "extracted_zip" -Recurse -Force
        }

        Write-Host "Unzipping '$InputPath' to 'extracted_zip'..."
        Expand-Archive -LiteralPath $InputPath -DestinationPath "extracted_zip" -Force
        # If older PowerShell, use 7z (uncomment below and comment out Expand-Archive):
        # & 7z x $InputPath -oextracted_zip

        $aniSearchRoot = "extracted_zip"

    }
    else {
        Write-Error "Error: '$InputPath' is not a directory or a .zip file."
        exit 1
    }
}

# --- Step 3: Search for Animeko.exe ---
Write-Host "Searching for 'Animeko.exe' under '$aniSearchRoot'..."
$aniExe = Get-ChildItem -Path $aniSearchRoot -Filter "Animeko.exe" -Recurse -Force | Select-Object -First 1

if (-not $aniExe) {
    Write-Error "Error: Animeko.exe not found in '$aniSearchRoot'."
    exit 1
}

Write-Host "Found Animeko.exe at: $($aniExe.FullName)"

# --- Step 4: Set environment variable & run Animeko.exe ---
Write-Host "Setting ANIMEKO_DESKTOP_TEST_TASK to '$TestString'..."
$env:ANIMEKO_DESKTOP_TEST_TASK = $TestString
$env:ANI_DISALLOW_PROJECT_DIRECTORIES_FALLBACK = "true"

Write-Host "Running Animeko.exe..."
$process = Start-Process -FilePath $aniExe.FullName -Wait -PassThru

if ($process.ExitCode -ne 0) {
    Write-Error "Animeko.exe exited with code $($process.ExitCode)."
    exit $process.ExitCode
}

Write-Host "Success: Animeko.exe exited with code 0."
exit 0
