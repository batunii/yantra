#!/usr/bin/env bash
# Launch the simulator build of Yantra on each main screen and take a screenshot of it.
#
#   scripts/ios-sim-shots.sh <SIM-UDID> <path/to/Yantra.app> <out-dir>
#
# Every launch is `-uitest-reset -uitest`: the App Group is wiped and seeded with `UITestFixture`
# (ios/Shared/UITestFixture.swift), made-up tasks with stable ids. No real workspace is read.
# Used by the `sim` job in .github/workflows/ios.yml; runs as well on any Mac with a booted simulator.
#
# A screenshot is not proof a screen works (CLAUDE.md): it proves the app launched on that route and
# was still alive a few seconds later, and shows what was drawn. The UI tests are the proof.
set -uo pipefail

udid=$1 app=$2 out=$3
bundle=ie.shoonya.yantra
mkdir -p "$out"

xcrun simctl install "$udid" "$app"
# The calendar route asks for the device calendar; grant it so the screen is drawn, not a dialog.
xcrun simctl privacy "$udid" grant calendar "$bundle" \
  || echo "::warning::calendar access was not granted to $bundle: the calendar shot may be a dialog"
xcrun simctl status_bar "$udid" override --time 9:41 --batteryState charged --batteryLevel 100 \
  || echo "::warning::the status bar was not fixed: shots will differ by clock and battery"

failed=0
shot() {
  local name=$1 route=$2
  local pid
  pid=$(xcrun simctl launch --terminate-running-process "$udid" "$bundle" \
          -uitest-reset -uitest -route "$route" | awk '{print $NF}')
  sleep 5
  xcrun simctl io "$udid" screenshot "$out/$name.png" >/dev/null 2>&1
  # Simulator apps are host processes: if the pid is gone the app died on this route.
  if [[ -z "$pid" ]] || ! ps -p "$pid" >/dev/null 2>&1; then
    echo "::error::app was not running 5 s after launch on -route $route"
    echo "$name  -route $route  NOT RUNNING" >>"$out/index.txt"
    failed=1
  else
    echo "$name  -route $route  ok (pid $pid)" >>"$out/index.txt"
  fi
}

shot 01-home            home
shot 02-list-groceries  open:fixture-groceries
shot 03-smart-today     open:fixture-today
shot 04-task-page       open:fixture-plain
shot 05-task-focused    open:fixture-focused
shot 06-week            week
shot 07-search          search
shot 08-calendar        calendar
shot 09-focus           focus
shot 10-stats           stats
shot 11-settings        settings
shot 12-github          github
shot 13-archive         archive
shot 14-marks           marks
shot 15-ink             ink:fixture-ink-drawn
shot 16-running-clock   start:fixture-plain:1500

xcrun simctl terminate "$udid" "$bundle" || true
cat "$out/index.txt"
exit $failed
