#!/bin/bash
#
# Copyright 2026 The Android Open Source Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     https://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#
# Adapted from github.com/android/appfunctions (agent/startAppFunctionTestingAgent).
#
# Builds and installs both demo apps, then launches the Agent through
# ShellIdentityInstrumentation so it holds EXECUTE_APP_FUNCTIONS.
# Opening the Agent from the launcher icon does NOT give it the permission.
#
# Usage: ./start_agent.sh [--no-install] [-s SERIAL]

set -e
cd "$(dirname "$0")"

PACKAGE_NAME="com.ericampire.demo.agent"
INSTRUMENTATION_NAME="${PACKAGE_NAME}/.ShellIdentityInstrumentation"
SERIAL=""
INSTALL=true

while [[ "$#" -gt 0 ]]; do
    case $1 in
        -s|--serial) SERIAL="$2"; shift ;;
        --no-install) INSTALL=false ;;
        -h|--help) echo "Usage: $0 [--no-install] [-s SERIAL]"; exit 0 ;;
        *) echo "Unknown parameter: $1"; exit 1 ;;
    esac
    shift
done

DEVICE_COUNT=$(adb devices | grep -v "List of devices attached" | grep -w "device" | wc -l | tr -d ' ')
if [[ -n "$SERIAL" ]]; then
    ADB="adb -s $SERIAL"
elif [[ "$DEVICE_COUNT" -eq 1 ]]; then
    SERIAL=$(adb devices | grep -v "List of devices attached" | grep -w "device" | awk '{print $1}')
    ADB="adb -s $SERIAL"
elif [[ "$DEVICE_COUNT" -eq 0 ]]; then
    echo "❌ No device connected."
    exit 1
else
    echo "❌ Several devices connected. Pick one with -s:"
    adb devices
    exit 1
fi
echo "📱 Device: $SERIAL"

if [ "$INSTALL" = true ]; then
    echo "🔨 Building and installing Garage and Agent..."
    ANDROID_SERIAL="$SERIAL" ./gradlew :garage:installDebug :agent:installDebug
fi

echo "🔍 Garage functions registered with the OS:"
$ADB shell cmd app_function list-app-functions --package com.ericampire.demo.garage | head -40 || true

FINGERPRINT=$($ADB shell dumpsys package $PACKAGE_NAME | grep PackageSignatures | awk -F 'signatures:\\[' '{print $2}' | awk -F '\\]' '{print $1}' | tr '[:upper:]' '[:lower:]')

SDK_VERSION=$($ADB shell getprop ro.build.version.sdk | tr -d '\r')
if [[ $SDK_VERSION -ge 37 && -n "$FINGERPRINT" ]]; then
    echo "🔑 Adding the Agent to the AppFunctions allowlist (API 37+)..."
    if $ADB shell cmd app_function help 2>&1 | grep -q "purge-allowlist-cache"; then
        $ADB shell cmd app_function purge-allowlist-cache
    fi
    if $ADB shell cmd allowlist help 2>&1 | grep -q "add-package-with-metadata-multimap"; then
        $ADB shell cmd allowlist add-package-with-metadata-multimap 2 ${PACKAGE_NAME}:${FINGERPRINT} android.allowlist.metadata.key.APP_FUNCTION_TYPE_DOWNLOADED:boolean:true "'*'" ignore:string:default
    else
        $ADB shell cmd allowlist add-package-multimap 2 ${PACKAGE_NAME}:${FINGERPRINT} "'*'"
    fi
    if $ADB shell cmd app_function help 2>&1 | grep -q "set-temporary-caller"; then
        $ADB shell cmd app_function flush-allowlist-changes
    fi
fi

$ADB shell am force-stop "$PACKAGE_NAME"
echo "🚀 Starting the Agent with EXECUTE_APP_FUNCTIONS..."
$ADB shell am instrument -w "$INSTRUMENTATION_NAME" > ./.instrumentation_output.txt 2>&1 &
PID=$!
sleep 2
if ! kill -0 $PID 2>/dev/null; then
    OUTPUT=$(cat ./.instrumentation_output.txt)
    echo "⚠️ Instrumentation failed: $OUTPUT"
    $ADB shell am start -n "$PACKAGE_NAME/.MainActivity" --es "EXTRA_INSTRUMENTATION_ERROR" "$OUTPUT"
    rm -f ./.instrumentation_output.txt
else
    echo "✅ Agent running. Keep this terminal open: closing it ends the privileged session."
    wait $PID
fi
