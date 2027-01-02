#!/bin/bash
# Проверка: приложение в фоне замечает добавление и удаление события
set -eux
PKG=ru.simple.calwidget
EVENTS=content://com.android.calendar/events
adb install -r CalendarWidget/app/build/outputs/apk/release/app-release.apk
adb shell pm grant $PKG android.permission.READ_CALENDAR
adb shell "content insert --uri 'content://com.android.calendar/calendars?caller_is_syncadapter=true&account_name=test&account_type=LOCAL' --bind account_name:s:test --bind account_type:s:LOCAL --bind name:s:test --bind calendar_displayName:s:test --bind visible:i:1 --bind sync_events:i:1 --bind calendar_access_level:i:700 --bind ownerAccount:s:test"
adb shell am start -W -n $PKG/.MainActivity
sleep 10
adb shell input keyevent KEYCODE_HOME
sleep 30
CAL=$(adb shell content query --uri content://com.android.calendar/calendars --projection _id | sed -n 's/.*_id=\([0-9]*\).*/\1/p' | head -1)
NOW=$(($(date +%s) * 1000))

adb logcat -c
adb shell content insert --uri $EVENTS --bind calendar_id:i:$CAL --bind title:s:Test --bind dtstart:l:$((NOW + 3600000)) --bind dtend:l:$((NOW + 7200000)) --bind eventTimezone:s:UTC
sleep 30
adb logcat -d -s CalWidget | tee added.txt

adb logcat -c
adb shell "content delete --uri $EVENTS --where \"title='Test'\""
sleep 30
adb logcat -d -s CalWidget | tee deleted.txt

# установка поверх: приложение должно само запуститься и перерисовать виджет
adb logcat -c
adb install -r CalendarWidget/app/build/outputs/apk/release/app-release.apk
sleep 30
adb logcat -d -s CalWidget | tee replaced.txt
echo "RESULT replaced: $(grep -o 'событий: .*' replaced.txt | sort | uniq -c | tr '\n' ';')"
grep "(система)" replaced.txt

adb shell dumpsys activity services $PKG | grep -E "ServiceRecord|isForeground"
adb logcat -d -b crash > crash.txt
echo "RESULT added: $(grep -o 'событий: .*' added.txt | sort | uniq -c | tr '\n' ';')"
echo "RESULT deleted: $(grep -o 'событий: .*' deleted.txt | sort | uniq -c | tr '\n' ';')"
grep "(служба)" added.txt
grep "(служба)" deleted.txt
# в списке виджетов должны быть оба размера
adb shell dumpsys appwidget > widgets.txt
grep "$PKG/$PKG.CalendarWidget}" widgets.txt
grep "$PKG/$PKG.CalendarWidgetSmall}" widgets.txt
# после добавления в списке одно событие, после удаления ни одного
tail -1 <(grep "событий:" added.txt) | grep "событий: 1"
tail -1 <(grep "событий:" deleted.txt) | grep "событий: 0"
if grep $PKG crash.txt; then exit 1; fi
