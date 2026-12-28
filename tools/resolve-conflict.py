#!/usr/bin/env python3
"""解决 git 冲突标记: resolve-conflict.py <file> ours|theirs

上游合并里只有两处冲突是预期内的：app/build.gradle.kts 的 versionCode/versionName
（版本号由我们自己定，取 theirs 后再改）和 README.md（我们自己的说明，取 ours）。
其它文件的冲突不要用它糊过去。
"""
import sys
path, side = sys.argv[1], sys.argv[2]   # side: ours|theirs
out, state = [], None
ours, theirs = [], []
with open(path, encoding='utf-8', errors='surrogateescape') as f:
    for line in f:
        if line.startswith('<<<<<<<'):
            state, ours, theirs = 'ours', [], []
        elif line.startswith('=======') and state == 'ours':
            state = 'theirs'
        elif line.startswith('>>>>>>>') and state == 'theirs':
            out.extend(ours if side == 'ours' else theirs)
            state = None
        elif state == 'ours':
            ours.append(line)
        elif state == 'theirs':
            theirs.append(line)
        else:
            out.append(line)
open(path, 'w', encoding='utf-8', errors='surrogateescape').write(''.join(out))
