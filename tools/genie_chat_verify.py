"""Recheck one hosted Chat response when tool output isn't included in the turn."""
from pathlib import Path
import json
import runpy
import sys


def main():
    if sys.platform == 'linux':
        import resource
        resource.setrlimit(resource.RLIMIT_CPU, (2, 2))
        resource.setrlimit(resource.RLIMIT_AS, (96 << 20, 96 << 20))
    checker = runpy.run_path(str(Path(__file__).with_name('verify_genie_program.py')))
    contract, reply = json.load(sys.stdin.buffer)
    parsed = checker['parse'](reply)
    receipt = checker['verify'](parsed['program'], checker['parse'](contract))
    print(json.dumps(receipt, separators=(',', ':')))


if __name__ == '__main__':
    try:
        main()
    except Exception:
        # Never log a wish, raw program, or a parser exception containing player data.
        sys.exit(1)
