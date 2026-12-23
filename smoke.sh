set -x
P=io.github.sshcsbb.clipcrate
adb install -r app/build/outputs/apk/debug/app-x86_64-debug.apk
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
mkdir -p shots
shot(){ adb exec-out screencap -p > shots/$1.png; }
tap(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml u.xml >/dev/null; xy=$(python3 -c "
import re,sys
s=open('u.xml').read();m=re.search(r'text=\"'+sys.argv[1]+r'\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s)
a=list(map(int,m.groups()));print((a[0]+a[2])//2,(a[1]+a[3])//2)" "$1"); adb shell input tap $xy; }
run(){ adb shell am start -n $P/.MainActivity -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "$1"; sleep 4; [ -n "$3" ] && tap "$3" && sleep 1; shot "$2-ready"; tap Download; sleep 3; shot "$2-running"
for i in $(seq 40); do sleep 5; adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml u.xml >/dev/null; grep -qE 'text="(Cancel)"' u.xml || break; done
python3 -c "
import re;print('RESULT $2',re.findall(r'text=\"([^\"]+)\"',open('u.xml').read()))"; shot "$2-end"; }
adb shell am start -n $P/.MainActivity; sleep 25; shot start
run "https://www.youtube.com/watch?v=aqz-KE-bpKQ" yt-audio
run "https://www.youtube.com/watch?v=aqz-KE-bpKQ" yt-video Video
run "https://archive.org/details/BigBuckBunny_124" archive
adb shell cmd uimode night yes; sleep 3; shot night
adb shell find /sdcard/Music /sdcard/Movies -type f -exec ls -la {} +
adb logcat -d | grep -E "AndroidRuntime|FATAL" | head -40
true
