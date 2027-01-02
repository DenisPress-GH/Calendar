# Только для съёмки: просим лаунчер поставить виджет на стол
p = 'CalendarWidget/app/src/main/java/ru/simple/calwidget/MainActivity.java'
s = open(p).read()
mark = '        super.onResume();\n'
assert mark in s
s = s.replace(mark, mark + '''        String pin = getIntent().getStringExtra("pin");
        if (pin != null) {
            getIntent().removeExtra("pin");
            AppWidgetManager.getInstance(this).requestPinAppWidget(
                    new android.content.ComponentName(getPackageName(), getPackageName() + "." + pin), null, null);
        }
''', 1)
open(p, 'w').write(s)
