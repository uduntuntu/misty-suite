$ErrorActionPreference = 'Stop'
$Root = $PSScriptRoot
if (-not $env:ANDROID_HOME) { throw 'Set ANDROID_HOME to the Android SDK path.' }
$Ndk = if ($env:ANDROID_NDK_HOME) { $env:ANDROID_NDK_HOME } else { Join-Path $env:ANDROID_HOME 'ndk\27.3.13750724' }
$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android26-clang.cmd'
$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS = '-C link-arg=-Wl,-z,max-page-size=16384'
Push-Location (Join-Path $Root 'rust')
try {
    cargo test --locked; if ($LASTEXITCODE -ne 0) { throw 'Rust tests failed' }
    cargo build --locked --release --target aarch64-linux-android; if ($LASTEXITCODE -ne 0) { throw 'Rust build failed' }
    $Dest = Join-Path $Root 'app\src\main\jniLibs\arm64-v8a'
    New-Item -ItemType Directory -Force $Dest | Out-Null
    Copy-Item 'target\aarch64-linux-android\release\libfineid_probe.so' $Dest -Force
} finally { Pop-Location }
