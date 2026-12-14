#!/usr/bin/env python3
"""Package all tracked files, including checked-out submodules, for a release."""
import gzip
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


class _DeterministicGzip(gzip.GzipFile):
    """Gzip stream with a fixed mtime so archives are byte-reproducible."""

    def __init__(self, fileobj):
        super().__init__(filename='', mode='wb', fileobj=fileobj, mtime=0)


with zipfile.ZipFile(out / f'{prefix}.zip', 'w', zipfile.ZIP_STORED) as z, \
        tarfile.open(fileobj=_DeterministicGzip((out / f'{prefix}.tar.gz').open('wb')), mode='w:') as t:
    for path in paths:
        f = Path(path)
        if not f.is_file() and not f.is_symlink():
            raise SystemExit(f'Missing tracked source: {path}. Initialize submodules recursively.')
        name = f'{prefix}/{path}'
        tar_info = t.gettarinfo(str(f), arcname=name)
        # Strip volatile metadata so two builds of the same commit match.
        tar_info.mtime = 0
        tar_info.uid = tar_info.gid = 0
        tar_info.uname = tar_info.gname = ''
        if f.is_symlink():
            t.addfile(tar_info)
        else:
            with open(f, 'rb') as handle:
                t.addfile(tar_info, handle)
        if f.is_symlink():
            zip_info = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            zip_info.create_system = 3
            zip_info.external_attr = 0o120777 << 16
            z.writestr(zip_info, os.readlink(f))
        else:
            zip_info = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            zip_info.compress_type = zipfile.ZIP_STORED
            zip_info.external_attr = (0o100644 << 16)
            with open(f, 'rb') as handle:
                z.writestr(zip_info, handle.read())
with zipfile.ZipFile(out / f'{prefix}.zip') as z:
    if z.testzip() is not None or f'{prefix}/README.md' not in z.namelist():
        raise SystemExit('Invalid source ZIP')
with tarfile.open(out / f'{prefix}.tar.gz') as t:
    if f'{prefix}/README.md' not in t.getnames():
        raise SystemExit('Invalid source TAR.GZ')
print(f'Packaged {len(paths)} tracked files including submodules')
