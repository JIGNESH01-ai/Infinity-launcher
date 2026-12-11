#!/usr/bin/env python3
"""Package all tracked files, including checked-out submodules, for a release."""
import os
import subprocess
import tarfile
import zipfile
from pathlib import Path

root = Path(__file__).resolve().parent.parent
os.chdir(root)
paths = subprocess.check_output(['git', 'ls-files', '-z', '--recurse-submodules']).decode().split('\0')
paths = sorted(set(p for p in paths if p))
out = root / 'out'
out.mkdir(exist_ok=True)
prefix = 'Infinity-Launcher-Source'
with zipfile.ZipFile(out / f'{prefix}.zip', 'w', zipfile.ZIP_DEFLATED, compresslevel=6) as z, \
        tarfile.open(out / f'{prefix}.tar.gz', 'w:gz') as t:
    for path in paths:
        f = Path(path)
        if not f.is_file() and not f.is_symlink():
            raise SystemExit(f'Missing tracked source: {path}. Initialize submodules recursively.')
        name = f'{prefix}/{path}'
        t.add(f, arcname=name, recursive=False)
        if f.is_symlink():
            info = zipfile.ZipInfo(name)
            info.create_system = 3
            info.external_attr = 0o120777 << 16
            z.writestr(info, os.readlink(f))
        else:
            z.write(f, name)
with zipfile.ZipFile(out / f'{prefix}.zip') as z:
    if z.testzip() is not None or f'{prefix}/README.md' not in z.namelist():
        raise SystemExit('Invalid source ZIP')
with tarfile.open(out / f'{prefix}.tar.gz') as t:
    if f'{prefix}/README.md' not in t.getnames():
        raise SystemExit('Invalid source TAR.GZ')
print(f'Packaged {len(paths)} tracked files including submodules')
