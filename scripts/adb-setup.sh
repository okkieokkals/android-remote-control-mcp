#!/usr/bin/env bash
# Install the foss debug Switchboard APK and turn on the pieces Phase 4 needs.
# Run from the repo root. Device serial: -s SERIAL or ADB_SERIAL.
# Optional MCP bearer token: SWITCHBOARD_BEARER_TOKEN (never printed).
#
# Nothing's Essential Key handlers are left commented out. Uncomment to disable
# them so scanCode 250 reaches this app, and uncomment the enable lines to undo.
#   # adb -s "$SERIAL" shell pm disable-user --user 0 com.nothing.ntessentialspace
#   # adb -s "$SERIAL" shell pm disable-user --user 0 com.nothing.ntessentialrecorder
#   # adb -s "$SERIAL" shell pm enable com.nothing.ntessentialspace
#   # adb -s "$SERIAL" shell pm enable com.nothing.ntessentialrecorder
set -euo pipefail

PACKAGE="${PACKAGE:-io.github.okkieokkals.switchboard}"
APK="${APK:-app/build/outputs/apk/foss/debug/app-foss-debug.apk}"
SERIAL="${ADB_SERIAL:-}"
DRY_RUN=0

SERVICE_CLASS="com.danielealbano.androidremotecontrolmcp.services.accessibility.McpAccessibilityService"
TRAMPOLINE_CLASS="com.danielealbano.androidremotecontrolmcp.services.mcp.AdbServiceTrampolineActivity"
RECEIVER_CLASS="com.danielealbano.androidremotecontrolmcp.services.mcp.AdbConfigReceiver"

usage() {
  cat <<'EOF'
Usage: scripts/adb-setup.sh [-s SERIAL] [--dry-run] [--apk PATH] [--package NAME]

  -s, --serial   adb device serial (default: ADB_SERIAL, else the only attached device)
  --dry-run      print adb commands, do not run them
  --apk          debug APK path (default: app/build/outputs/apk/foss/debug/app-foss-debug.apk)
  --package      application id (default: io.github.okkieokkals.switchboard)

SWITCHBOARD_BEARER_TOKEN, when set, is sent to AdbConfigReceiver and is never echoed.
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    -s | --serial)
      [[ $# -ge 2 ]] || {
        echo "missing serial" >&2
        exit 1
      }
      SERIAL="$2"
      shift 2
      ;;
    --dry-run)
      DRY_RUN=1
      shift
      ;;
    --apk)
      [[ $# -ge 2 ]] || {
        echo "missing apk path" >&2
        exit 1
      }
      APK="$2"
      shift 2
      ;;
    --package)
      [[ $# -ge 2 ]] || {
        echo "missing package" >&2
        exit 1
      }
      PACKAGE="$2"
      shift 2
      ;;
    -h | --help)
      usage
      exit 0
      ;;
    *)
      echo "unknown argument: $1" >&2
      usage >&2
      exit 1
      ;;
  esac
done

if [[ ! "$PACKAGE" =~ ^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$ ]]; then
  echo "invalid package name" >&2
  exit 1
fi

run() {
  if [[ "$DRY_RUN" -eq 1 ]]; then
    local arg
    for arg in "$@"; do
      printf '%q ' "$arg"
    done
    printf '\n'
  else
    "$@"
  fi
}

# Single-quote a value for the device shell. Embedded quotes become '\''.
quote_for_remote_sh() {
  local value=$1
  local escaped=${value//\'/\'\\\'\'}
  printf "'%s'" "$escaped"
}

if [[ -z "$SERIAL" ]]; then
  if [[ "$DRY_RUN" -eq 1 ]]; then
    echo "dry-run needs -s or ADB_SERIAL" >&2
    exit 1
  fi
  mapfile -t attached < <(adb devices | awk 'NR > 1 && $2 == "device" { print $1 }')
  if [[ "${#attached[@]}" -ne 1 ]]; then
    echo "expected one adb device, found ${#attached[@]}; pass -s or set ADB_SERIAL" >&2
    exit 1
  fi
  SERIAL="${attached[0]}"
fi

if [[ ! "$SERIAL" =~ ^[A-Za-z0-9._:-]+$ ]]; then
  echo "invalid device serial" >&2
  exit 1
fi

COMPONENT="${PACKAGE}/${SERVICE_CLASS}"
if [[ ! "$COMPONENT" =~ ^[A-Za-z0-9._/-]+$ ]]; then
  echo "invalid accessibility component" >&2
  exit 1
fi

if [[ "$DRY_RUN" -eq 0 && ! -f "$APK" ]]; then
  echo "APK not found: $APK" >&2
  exit 1
fi

run adb -s "$SERIAL" install -r "$APK"
run adb -s "$SERIAL" shell pm grant "$PACKAGE" android.permission.WRITE_SECURE_SETTINGS
run adb -s "$SERIAL" shell pm grant "$PACKAGE" android.permission.POST_NOTIFICATIONS
run adb -s "$SERIAL" shell appops set "$PACKAGE" WRITE_SETTINGS allow

# Append this service to enabled_accessibility_services. Never replace the existing list.
accessibility_script=$(
  cat <<EOF
current=\$(settings get secure enabled_accessibility_services 2>/dev/null || true)
component=${COMPONENT}
case "\$current" in
  ""|null)
    updated=\$component
    ;;
  *)
    case ":\$current:" in
      *":\$component:"*)
        updated=\$current
        ;;
      *)
        updated=\$current:\$component
        ;;
    esac
    ;;
esac
settings put secure enabled_accessibility_services "\$updated"
settings put secure accessibility_enabled 1
EOF
)
run adb -s "$SERIAL" shell "$accessibility_script"

if [[ -n "${SWITCHBOARD_BEARER_TOKEN:-}" ]]; then
  if [[ "$SWITCHBOARD_BEARER_TOKEN" == *$'\n'* || "$SWITCHBOARD_BEARER_TOKEN" == *$'\r'* ]]; then
    echo "SWITCHBOARD_BEARER_TOKEN must be a single line" >&2
    exit 1
  fi
  receiver="${PACKAGE}/${RECEIVER_CLASS}"
  if [[ "$DRY_RUN" -eq 1 ]]; then
    printf '%q ' adb -s "$SERIAL" shell am broadcast \
      -a "${PACKAGE}.ADB_CONFIGURE" \
      -n "$receiver" \
      --es bearer_token
    printf '%s\n' '<redacted>'
  else
    quoted_token="$(quote_for_remote_sh "$SWITCHBOARD_BEARER_TOKEN")"
    adb -s "$SERIAL" shell \
      "am broadcast -a ${PACKAGE}.ADB_CONFIGURE -n ${receiver} --es bearer_token ${quoted_token}"
  fi
fi

run adb -s "$SERIAL" shell am start \
  -n "${PACKAGE}/${TRAMPOLINE_CLASS}" \
  --es action start

if [[ "$DRY_RUN" -eq 1 ]]; then
  cat <<EOF
# adb -s ${SERIAL} shell pm disable-user --user 0 com.nothing.ntessentialspace
# adb -s ${SERIAL} shell pm disable-user --user 0 com.nothing.ntessentialrecorder
# adb -s ${SERIAL} shell pm enable com.nothing.ntessentialspace
# adb -s ${SERIAL} shell pm enable com.nothing.ntessentialrecorder
EOF
fi
