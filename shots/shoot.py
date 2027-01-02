import base64, re, subprocess, time, datetime, zoneinfo

PKG = 'ru.simple.calwidget'

def adb(*a, check=True):
    return subprocess.run(['adb', *a], check=check, capture_output=True).stdout

def sh(cmd, check=True):
    return adb('shell', cmd, check=check).decode(errors='replace')

def wait_boot():
    adb('wait-for-device')
    while sh('getprop sys.boot_completed', check=False).strip() != '1':
        time.sleep(3)
    time.sleep(25)

adb('root'); time.sleep(5); adb('wait-for-device')
sh('setprop persist.sys.locale ru-RU; setprop persist.sys.timezone Europe/Moscow; settings put system time_12_24 24')
sh('stop; sleep 5; start'); time.sleep(10); wait_boot()
adb('install', '-r', 'CalendarWidget/app/build/outputs/apk/release/app-release.apk')
sh(f'pm grant {PKG} android.permission.READ_CALENDAR')
acc = 'caller_is_syncadapter=true&account_name=demo&account_type=LOCAL'
for name in ['Личные', 'Работа']:
    sh(f"content insert --uri 'content://com.android.calendar/calendars?{acc}' --bind account_name:s:demo --bind account_type:s:LOCAL "
       f"--bind name:s:{name} --bind calendar_displayName:s:{name} --bind visible:i:1 --bind sync_events:i:1 --bind calendar_access_level:i:700 --bind ownerAccount:s:demo")
ids = re.findall(r'_id=(\d+)', sh('content query --uri content://com.android.calendar/calendars --projection _id'))

tz = zoneinfo.ZoneInfo('Europe/Moscow')
today = datetime.datetime.now(tz).date()

def event(title, days, hour=None, cal=0):
    d = today + datetime.timedelta(days=days)
    if hour is None:
        start = datetime.datetime(d.year, d.month, d.day, tzinfo=datetime.timezone.utc)
        length, extra = 86400, '--bind allDay:i:1 --bind eventTimezone:s:UTC'
    else:
        start = datetime.datetime(d.year, d.month, d.day, hour, tzinfo=tz)
        length, extra = 3600, '--bind eventTimezone:s:Europe/Moscow'
    b = int(start.timestamp() * 1000)
    sh(f"content insert --uri content://com.android.calendar/events --bind calendar_id:i:{ids[cal]} --bind title:s:'{title}' "
       f"--bind dtstart:l:{b} --bind dtend:l:{b + length * 1000} {extra}")

event('День рождения Анны', 0)
event('Купить подарки', 0)
event('Ужин с друзьями', 0, 23, 0)
event('Прогулка в парке', 1, 12)
event('Планёрка', 2, 10, 1)
event('Стоматолог', 3, 15)
event('Сдать отчёт', 5, None, 1)
event('Кино', 8, 19)
event('Оплатить интернет', 12)

def start(*extra):
    sh(f'am start -W -n {PKG}/.MainActivity ' + ' '.join(extra))
    time.sleep(5)

def find(pattern):
    sh('uiautomator dump /sdcard/ui.xml')
    xml = sh('cat /sdcard/ui.xml')
    for node in re.findall(r'<node [^>]*>', xml):
        text = re.search(r' text="([^"]*)"', node).group(1)
        if re.search(pattern, text, re.I):
            x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
            return (x1 + x2) // 2, (y1 + y2) // 2
    print('не найдено', pattern, re.findall(r' text="([^"]+)"', xml))

def shot(name):
    png = adb('exec-out', 'screencap', '-p')
    open(name + '.png', 'wb').write(png)
    jpg = subprocess.run(['convert', name + '.png', '-quality', '85', 'jpg:-'], check=True, capture_output=True).stdout
    b = base64.b64encode(jpg).decode()
    for i in range(0, len(b), 1000):
        print(f'SHOT {name} {b[i:i + 1000]}', flush=True)

sh('settings put global sysui_demo_allowed 1')
demo = 'am broadcast -a com.android.systemui.demo -e command '
for c in ['enter', 'clock -e hhmm 0900', 'battery -e level 90 -e plugged false', 'notifications -e visible false']:
    sh(demo + c)

for name, args in [('settings', []), ('calendars', ['--es screen calendars']),
                   ('look', ['--es screen look']), ('agenda', ['--es screen agenda'])]:
    sh(f'am force-stop {PKG}')
    start(*args)
    shot(name)

for widget in ['CalendarWidget', 'CalendarWidgetSmall']:
    sh(f'am force-stop {PKG}')
    start(f'--es pin {widget}')
    time.sleep(3)
    pos = find(r'добавить|add ')
    if pos:
        sh('input tap %d %d' % pos)
    time.sleep(6)
    sh('input keyevent KEYCODE_HOME'); time.sleep(8)
    shot('home_' + widget)
sh('input swipe 900 1200 150 1200 300'); time.sleep(5)
shot('home_page2')
