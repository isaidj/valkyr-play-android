#!/usr/bin/env python3
"""Build the Valkyr Play Rust engine JNI library (libopennow_engine.so) for every packaged ABI.

Toolchain setup inherited from the former build_nvst.py. Opus builds with CMake; some shared crates generate
bindings with bindgen, which needs the NDK sysroot instead of the host headers.
"""
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys

ndk = Path(sys.argv[1])
output = Path(sys.argv[2])
only_abis = set(sys.argv[3].split(',')) if len(sys.argv) > 3 and sys.argv[3] else None
root = Path(__file__).resolve().parents[1] / 'engine'
host = {'Darwin': 'darwin-x86_64', 'Linux': 'linux-x86_64', 'Windows': 'windows-x86_64'}[platform.system()]
toolchain = ndk / 'toolchains/llvm/prebuilt' / host / 'bin'
sysroot = ndk / 'toolchains/llvm/prebuilt' / host / 'sysroot'
cargo = os.environ.get('CARGO') or shutil.which('cargo') or str(Path.home() / '.cargo/bin/cargo')
cmake = os.environ.get('CMAKE')
if not cmake:
    # Opus (audiopus_sys) builds with CMake. Prefer the SDK copy so a host CMake is never picked
    # for an Android cross-build (same rule as the former build_nvst.py).
    candidates = list((ndk.parents[1] / 'cmake').glob('*/bin/cmake' + ('.exe' if os.name == 'nt' else '')))
    if candidates:
        cmake = str(max(candidates, key=lambda p: tuple(int(v) for v in p.parents[1].name.split('.') if v.isdigit())))
if not cmake:
    cmake = shutil.which('cmake')
if not cmake:
    raise SystemExit('Install CMake through Android SDK Manager or set CMAKE to its executable.')
if 'CARGO' not in os.environ and (Path.home() / '.cargo/bin/cargo').exists():
    cargo = str(Path.home() / '.cargo/bin/cargo')
for abi, target, clang_target in [
    ('arm64-v8a', 'aarch64-linux-android', 'aarch64-linux-android'),
    ('armeabi-v7a', 'armv7-linux-androideabi', 'armv7a-linux-androideabi'),
    ('x86_64', 'x86_64-linux-android', 'x86_64-linux-android'),
    ('x86', 'i686-linux-android', 'i686-linux-android'),
]:
    if only_abis and abi not in only_abis:
        continue
    env = os.environ.copy()
    suffix = '.cmd' if os.name == 'nt' else ''
    cc = str(toolchain / (clang_target + '23-clang' + suffix))
    key = target.replace('-', '_')
    env['CARGO_TARGET_' + target.upper().replace('-', '_') + '_LINKER'] = cc
    env['CC_' + key] = cc
    env['AR_' + key] = str(toolchain / ('llvm-ar.exe' if os.name == 'nt' else 'llvm-ar'))
    env['CXX_' + key] = str(toolchain / (clang_target + '23-clang++' + suffix))
    env['BINDGEN_EXTRA_CLANG_ARGS_' + key] = f'--sysroot="{sysroot}" --target={clang_target}23'
    env['CMAKE'] = cmake
    ninja = Path(cmake).with_name('ninja' + ('.exe' if os.name == 'nt' else ''))
    if ninja.exists():
        env.setdefault('CMAKE_GENERATOR', 'Ninja')
        env['PATH'] = str(ninja.parent) + os.pathsep + env.get('PATH', '')
    env['OPUS_NO_PKG'] = '1'
    env['OPENNOW_ANDROID_NDK'] = str(ndk)
    env['OPENNOW_ANDROID_ABI'] = abi
    env['CMAKE_TOOLCHAIN_FILE'] = str(root / 'android-toolchain.cmake')
    env['CARGO_TARGET_DIR'] = str(root / 'target')
    env['RUSTFLAGS'] = env.get('RUSTFLAGS', '') + ' -C link-arg=-Wl,-z,max-page-size=16384'
    if target == 'aarch64-linux-android':
        # Same RustCrypto cfgs as the former NVST build; runtime HWCAP checks keep the software fallback.
        env['RUSTFLAGS'] += ' --cfg aes_armv8 --cfg polyval_armv8'
    subprocess.run([cargo, 'build', '--locked', '--release', '--manifest-path', str(root / 'Cargo.toml'), '--target', target], env=env, check=True)
    destination = output / abi
    destination.mkdir(parents=True, exist_ok=True)
    shutil.copy2(root / 'target' / target / 'release/libopennow_engine.so', destination)
