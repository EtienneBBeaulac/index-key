"""Run the shipped Android shell program with isolated shell commands and a temporary receipt."""
import os
import subprocess
import tempfile
from pathlib import Path

script = Path(__file__).resolve().parents[1].joinpath('direct.sh').read_text()
harness = '''
id() { echo 2000; }
am() {
    case "$1" in
        get-current-user) echo "$PROFILE" ;;
        force-stop) echo restart >>actions ;;
        start) return 0 ;;
    esac
}
sleep() { :; }
ps() {
    echo "110200 coredevices.coreapp"
    [ "$FAIL_RESTART" = yes ] || echo "10200 coredevices.coreapp"
}
cmd() {
    if [ "$1" = package ]; then
        echo 'package:coredevices.coreapp uid:10200'
        [ "$SHARED" != yes ] || echo 'package:other uid:10200'
        return 0
    fi
    if [ "$2" = set ]; then
        echo "$8" >state
        echo "$8" >>actions
        return 0
    fi
    case "$(cat state)" in
        allow) echo 'BLUETOOTH_SCAN: allow; time=+2m ago' ;;
        ignore) echo 'Uid mode: BLUETOOTH_SCAN: ignore'; echo 'BLUETOOTH_SCAN: allow; time=+2m ago' ;;
        custom) echo 'Uid mode: BLUETOOTH_SCAN: deny'; echo 'BLUETOOTH_SCAN: allow' ;;
        unknown) echo 'No operations.' ;;
    esac
}
dumpsys() { echo "Direct primary=true session=$SESSION scan=LISTENING ageMs=$AGE"; }
'''
with tempfile.TemporaryDirectory() as tmp:
    root = Path(tmp)
    state = root / 'state'
    actions = root / 'actions'
    code = harness + script.replace('/data/local/tmp/', '"$PWD"/')

    def run(arg, ok, **options):
        env = dict(os.environ, PROFILE='0', SHARED='no', SESSION='MEDIA_DIRECT', AGE='120', FAIL_RESTART='no')
        p = subprocess.run(['sh', '-s', arg], input=code, text=True, capture_output=True,
                           cwd=tmp, env={**env, **options}, timeout=10)
        if (p.returncode == 0) != ok:
            raise AssertionError((arg, p.stdout, p.stderr))

    for mode in ['ignore', 'custom', 'unknown']:
        state.write_text(mode)
        run('direct', False)
    state.write_text('allow')
    for flags in [dict(SHARED='yes'), dict(PROFILE='10'), dict(AGE='-1'),
                  dict(AGE='60001'), dict(SESSION='PREVIEW'), dict(SESSION='MEDIA_FAST')]:
        run('direct', False, **flags)
    run('restore', False)
    run('status', True)
    assert not actions.exists()
    for player in ['MEDIA_DIRECT', 'BOOK_DIRECT']:
        run('direct', True, SESSION=player)
        assert state.read_text().strip() == 'ignore'
        run('direct', False)
        run('restore', True, SESSION='absent')
        assert state.read_text().strip() == 'allow'
    run('direct', False, FAIL_RESTART='yes')
    assert state.read_text().strip() == 'allow'
    run('restore', True)
    assert not list(root.glob('index-key-scan-*'))
    print('Direct setup, refusal, rollback and restore checks passed')
