#!/usr/bin/env python3
"""Plays Skills and Powers for real: a dev server and a client on a virtual display, then checks through RCON, the
keyboard and the saved player file.

  python3 tools/qa/run_qa.py 26.3 fabric

Needs an X display (DISPLAY) with xdotool and ImageMagick, and QA_JAVA_HOME for Gradle. Logs and shots go to $QA_LOGS.
The player starts from a 2.1.0 save with one seeded origin, so the run also covers upgrading.
"""
import base64
import json
import os
import signal
import subprocess
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
sys.path.insert(0, str(HERE))
from client import PLAYER, Session  # noqa: E402

UUID = '35ddc670-85bb-3ccd-9416-7e1a75745779'  # The offline id of PLAYER.
FAILURES = []


def check(name, ok, detail=''):
    print(('PASS ' if ok else 'FAIL ') + name + (f'  [{str(detail)[:500]}]' if detail and not ok else ''), flush=True)
    if not ok:
        FAILURES.append(name)


def prepare(server: Path, client: Path):
    server.mkdir(parents=True, exist_ok=True)
    client.mkdir(parents=True, exist_ok=True)
    (server / 'eula.txt').write_text('eula=true\n')
    (server / 'server.properties').write_text('\n'.join([
        'online-mode=false', 'enable-rcon=true', 'rcon.password=qa', 'rcon.port=25575', 'broadcast-rcon-to-ops=false', 'level-name=qa_world',
        'level-seed=skills-qa', 'gamemode=survival', 'difficulty=peaceful', 'spawn-protection=0', 'view-distance=6', 'simulation-distance=6',
        'max-tick-time=-1', 'white-list=false', '']))
    # Forge 47 dev servers crash advertising themselves to LAN (the pinger class is client-only in dev).
    (server / 'defaultconfigs').mkdir(exist_ok=True)
    (server / 'defaultconfigs' / 'forge-server.toml').write_text('[server]\n\tadvertiseDedicatedServerToLan = false\n')
    # Without a data version the game reads the keys as pre-1.13 numbers and drops them. 3465 is 1.20.1.
    (client / 'options.txt').write_text('\n'.join([
        'version:3465',
        'onboardAccessibility:false', 'skipMultiplayerWarning:true', 'joinedFirstServer:true', 'tutorialStep:none', 'pauseOnLostFocus:false',
        'guiScale:3', 'key_key.elementals.cast_5:key.keyboard.y', '']))
    # A 2.1.0 save: one seed eaten, 60 bonus points in all, four slots, no origin flag.
    save = server / 'qa_world' / 'remnants_powers' / f'{UUID}.json'
    save.parent.mkdir(parents=True, exist_ok=True)
    save.write_text(json.dumps({'format': 2, 'origin': 'pyromancy', 'level': 0, 'xp': 0, 'bonus_points': 60, 'tomes_used': 0,
                                'allocated': ['pyro.start'], 'slots': ['', '', '', ''], 'cooldowns': {}, 'timers': {}, 'essence': 100,
                                'cast_count': 0, 'migrated': True}))
    # Forge and NeoForge show the config as it was; an existing 2.1.0 general.json has no ability_slots.
    general = server / 'config' / 'remnants' / 'skills_and_powers' / 'general.json'
    general.parent.mkdir(parents=True, exist_ok=True)
    general.write_text(json.dumps({'combat': {'global_cooldown_ticks': 6}}))
    return save, general


def start(workspace, loader, task, log, extra=()):
    env = dict(os.environ, JAVA_HOME=os.environ.get('QA_JAVA_HOME', os.environ.get('JAVA_HOME', '')), LIBGL_ALWAYS_SOFTWARE='1',
               GALLIUM_DRIVER='llvmpipe', SDL_VIDEO_FORCE_EGL='1')
    env.pop('CI', None)  # On CI Fabric Loom would start the client on a display of its own.
    return subprocess.Popen(['./gradlew', f':{loader}:{task}', '--no-daemon', *extra], cwd=ROOT / workspace, env=env, stdout=open(log, 'w'),
                            stderr=subprocess.STDOUT, start_new_session=True)


def wait_log(log, needle, seconds, process):
    end = time.time() + seconds
    while time.time() < end:
        text = log.read_text(errors='replace') if log.exists() else ''
        if needle in text:
            return True
        if process.poll() is not None:
            return False
        time.sleep(3)
    return False


def main():
    workspace, loader = sys.argv[1:3]
    logs = Path(os.environ.get('QA_LOGS', '/tmp/skills-qa'))
    logs.mkdir(parents=True, exist_ok=True)
    base = ROOT / workspace / loader
    # These workspaces keep Gradle's default run folder for both sides.
    shared = (workspace, loader) in (('1.20.1', 'fabric'), ('1.20.1', 'forge'), ('1.21.1', 'neoforge'))
    server_dir = base / ('run' if shared else 'runs/server')
    client_dir = base / ('run' if shared else 'runs/client')
    save, general = prepare(server_dir, client_dir)
    started = []
    try:
        server_log, client_log = logs / 'server.log', logs / 'client.log'
        started.append(start(workspace, loader, 'runServer', server_log))
        if not wait_log(server_log, 'RCON running', 1500, started[0]):
            check('server starts', False, server_log.read_text(errors='replace')[-1500:])
            return
        started.append(start(workspace, loader, 'runClient', client_log, [f'-PclientArgs=--username {PLAYER} --quickPlayMultiplayer localhost']))
        if not wait_log(server_log, f'{PLAYER} joined', 720, started[1]):
            shot(Session(os.environ.get('DISPLAY', ':1')), logs, 'client-did-not-join')
            check('client joins', False, client_log.read_text(errors='replace')[-1500:])
            return
        check('server starts and the client joins', True)
        time.sleep(8)
        play(Session(os.environ.get('DISPLAY', ':1')), save, general, logs)
    finally:
        for process in started:
            try:
                os.killpg(process.pid, signal.SIGTERM)
            except ProcessLookupError:
                pass
        for name in ('server', 'client'):
            text = (logs / f'{name}.log').read_text(errors='replace') if (logs / f'{name}.log').exists() else ''
            bad = [line for line in text.splitlines() if ('com.naizo' in line or 'Remnants Skills' in line)
                   and any(w in line for w in ('ERROR', 'WARN', 'Exception', '\tat '))]
            check(f'no mod errors in the {name} log', not bad, bad[:5])
        print(f'{len(FAILURES)} failure(s): {FAILURES}', flush=True)


def shot(s, logs, name):
    path = s.shot(logs / f'{name}.png')
    small = subprocess.run(['convert', str(path), '-trim', '+repage', '-resize', '1280x>', '-quality', '55', 'jpg:-'], capture_output=True).stdout
    print(f'BEGIN SHOT {name}\n{base64.encodebytes(small).decode()}END SHOT', flush=True)


def focus_other(s, tried):
    """NeoForge 26.3 has more than one window by that name; give the keyboard to the next one not tried yet."""
    run = lambda *a: subprocess.run(['xdotool', *a], env=s.env, capture_output=True, text=True).stdout
    under = [line[7:] for line in run('getmouselocation', '--shell').splitlines() if line.startswith('WINDOW=')]
    every = under + run('search', '--onlyvisible', '--name', '').split()
    for w in every:
        print('window', w, repr(run('getwindowname', w).strip()), run('getwindowgeometry', w).replace('\n', ' '), flush=True)
    for w in every:
        if w not in tried:
            s.window = lambda: w
            return tried + [w]
    return tried


def play(s, save, general, logs):
    def profile():
        s.cmd(f'powers points add {PLAYER} 0')  # Every admin command saves the player file.
        return json.loads(save.read_text())

    def eat(item, done):
        s.cmd(f'item replace entity {PLAYER} weapon.mainhand with elementals:{item} 8')
        s.wait(0.5)
        for _ in range(4):  # The first click can be lost to the window grabbing the mouse.
            s.hold(3, 2.6)
            s.wait(0.6)
            if done(profile()):
                return True
        return False

    s.cmd('forceload add 0 0 15 15')
    s.wait(4)
    s.cmd('fill 0 119 0 15 119 15 minecraft:stone', 'fill 0 120 0 15 126 15 minecraft:air')
    s.cmd('time set 6000', 'effect clear ' + PLAYER)
    s.tp(8.5, 120, 2.5, 0, 0)
    s.wait(3)
    p = profile()
    check('a 2.1.0 save keeps its points and node', p['bonus_points'] == 60 and p['allocated'] == ['pyro.start'], p)
    check('a 2.1.0 save counts as having had its free origin', p.get('origin_point_granted') is True, p)
    check('an old general.json gains ability_slots 6', json.loads(general.read_text())['combat'].get('ability_slots') == 6, general.read_text())

    # Roklum's trick: refund, eat another seed, repeat.
    for n, (item, node) in enumerate([('water_element_food', 'tide.start'), ('fire_element_food', 'pyro.start'), ('fire_element_food', 'pyro.start')]):
        s.cmd(f'powers reset {PLAYER}')
        check(f'refund {n + 1} empties the tree', profile()['allocated'] == [])
        check(f'seed {n + 1} after a refund works', eat(item, lambda q: q['allocated'] == [node]), profile())
        check(f'seed {n + 1} after a refund adds no point', profile()['bonus_points'] == 60, profile())
    s.cmd(f'item replace entity {PLAYER} weapon.mainhand with minecraft:air')

    for node in ('pyro.ability.inferno_wave', 'pyro.ability.meteor', 'tide.ability.frost_lance', 'pyro.ability.ember_shield', 'tide.ability.tidebinder'):
        s.cmd(f'powers grant {PLAYER} "{node}"')
    want = ['ember_bolt', 'inferno_wave', 'meteor', 'frost_lance', 'ember_shield', 'tidebinder', '', '']
    check('six abilities fill six slots', profile()['slots'] == want, profile()['slots'])

    # A vanilla key first: when that one doesn't land either, the test window has no keyboard focus.
    def hotbar():
        return s.cmd(f'data get entity {PLAYER} SelectedItemSlot').strip()[-1:]

    tried = []
    for _ in range(8):
        s.key('4')
        s.wait(0.6)
        if hotbar() == '3':
            break
        tried = focus_other(s, tried)
    check('the window takes vanilla keys', hotbar() == '3', hotbar())

    s.cmd(f'powers cooldowns {PLAYER}')
    before = profile()['cast_count']
    s.key('y')
    s.wait(1)
    q = profile()
    check('the slot 5 key casts slot 5', q['cast_count'] == before + 1 and 'ember_shield' in q['cooldowns'], q)
    s.key('r')
    s.wait(1)
    shot(s, logs, 'hud-six-slots')
    s.key('i')
    s.wait(2)
    s.move(700, 300)
    shot(s, logs, 'tree-six-slots')
    s.key('Escape')
    s.wait(1)

    def slots(count):
        value = json.loads(general.read_text())
        value['combat']['ability_slots'] = count
        general.write_text(json.dumps(value))
        s.cmd('powers reload')
        return profile()['slots']

    got = slots(4)
    check('four slots leaves the first four', got == want[:4] + [''] * 4, got)
    s.cmd(f'powers cooldowns {PLAYER}')
    before = profile()['cast_count']
    s.key('y')
    s.wait(1)
    check('a slot the server turned off does not cast', profile()['cast_count'] == before)
    got = slots(8)
    check('eight slots fills them again', got == want, got)
    s.cmd(f'powers grant {PLAYER} "tide.ability.glacial_prison"', f'powers grant {PLAYER} "tide.ability.tidal_surge"')
    check('eight abilities fill eight slots', all(profile()['slots']), profile()['slots'])
    s.wait(1)
    shot(s, logs, 'hud-eight-slots')


if __name__ == '__main__':
    main()
    sys.exit(1 if FAILURES else 0)
