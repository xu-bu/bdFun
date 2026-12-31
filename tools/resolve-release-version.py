"""解析发布版本：手动输入优先；push 时基于已有正式版标签自动递增。"""
import re
import subprocess
import sys

STABLE_TAG = re.compile(r'^v(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)$')
# 本仓库第一个正式版。任何正式版的 versionCode 都大于 preview（1.0.0 = 10000，preview-7.99 = 799），可以直接覆盖升级。
FIRST_STABLE = (1, 0, 0)


def next_stable(tags):
    """取最大的正式版标签递增末位，99 向前进位；还没有正式版时从 1.0.0 开始。"""
    versions = [tuple(map(int, m.groups())) for m in map(STABLE_TAG.match, tags or ()) if m]
    highest = max(versions, default=(0, 0, 0))
    if highest < FIRST_STABLE:
        return '%d.%d.%d' % FIRST_STABLE
    # 与 versionCode = x×10000 + y×100 + z 同一套进位，保证新版本的 code 一定更大。
    code = highest[0] * 10000 + highest[1] * 100 + highest[2] + 1
    if code > 9999999:
        raise SystemExit('正式版本号超出范围')
    return '%d.%d.%d' % (code // 10000, code // 100 % 100, code % 100)


def resolve(input_version, tags):
    """手动发布尊重输入；自动发布取下一个未被占用的正式版本。"""
    return input_version or next_stable(tags)


def main():
    input_version = sys.argv[1] if len(sys.argv) > 1 else ''
    tags = [] if input_version else subprocess.check_output(
        ['git', 'tag', '--list', 'v*'], text=True,
    ).splitlines()
    print('RELEASE_VERSION=' + resolve(input_version, tags))


if __name__ == '__main__':
    main()
