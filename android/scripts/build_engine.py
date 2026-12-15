#!/usr/bin/env python3
"""Build the Valkyr Play Rust engine JNI library (libopennow_engine.so) for every packaged ABI.

Same toolchain setup as build_nvst.py. The engine has no CMake dependencies, but some shared
crates generate bindings with bindgen, which needs the NDK sysroot instead of the host headers.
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
    env['BINDGEN_EXTRA_CLANG_ARGS_' + key] = f'--sysroot={sysroot} --target={clang_target}23'
    env['CARGO_TARGET_DIR'] = str(root / 'target')
    env['RUSTFLAGS'] = env.get('RUSTFLAGS', '') + ' -C link-arg=-Wl,-z,max-page-size=16384'
    if target == 'aarch64-linux-android':
        # Same RustCrypto cfgs as build_nvst.py; runtime HWCAP checks keep the software fallback.
        env['RUSTFLAGS'] += ' --cfg aes_armv8 --cfg polyval_armv8'
    subprocess.run([cargo, 'build', '--locked', '--release', '--manifest-path', str(root / 'Cargo.toml'), '--target', target], env=env, check=True)
    destination = output / abi
    destination.mkdir(parents=True, exist_ok=True)
    shutil.copy2(root / 'target' / target / 'release/libopennow_engine.so', destination)
