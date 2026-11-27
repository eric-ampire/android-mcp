# Android MCP demo: Garage + Agent

Two apps that show what AppFunctions ("Android MCP") bring:

| App | Role | Package |
|---|---|---|
| **Garage** | The "MCP server": exposes its features as AppFunctions | `com.ericampire.demo.garage` |
| **Agent** | The "MCP client": discovers those functions through the OS and lets Claude call them | `com.ericampire.demo.agent` |

The Agent never links to Garage's code. It only knows what the platform registry tells it.

```
User ──▶ Agent app ──(tools)──▶ Claude API        (the model only CHOOSES)
            │
            └── AppFunctionManager ──Binder──▶ Garage AppFunctionService   (EXECUTION stays on the phone)
```

## Garage: the functions

| Function | What it does |
|---|---|
| `listVehicles()` | Jet ski, snowmobile, electric motorcycle, with their `vehicleId` |
| `getVehicleStatus(vehicleId)` | Energy %, range, lock, location, days to next service |
| `setVehicleLock(vehicleId, locked)` | Remote lock / unlock ("hardware" action) |
| `addReminder(vehicleId, title, dueInDays?)` | Maintenance reminder |
| `listReminders(vehicleId?)` | Open reminders |

Every KDoc says the required call order and how to recover from each error, like Google's ChatApp.
`res/xml/app_metadata.xml` gives the app-level domain, operational patterns and constraints.
The Garage screen updates live and logs every call under **Called by an agent**.

Demo data: the jet ski has 18% fuel, is unlocked and its service is due in 4 days; the
electric motorcycle's service is 3 days overdue.

## Setup

1. Android Studio (recent canary that supports AGP 9.5) and an emulator or device on
   **Android 16 (API 36) or 17 (API 37)** with a Google APIs image.
2. In `local.properties` at the project root:
   ```
   ANTHROPIC_API_KEY=sk-ant-...
   # optional, defaults to claude-sonnet-5-5
   CLAUDE_MODEL=claude-sonnet-5-5
   ```
3. Build, install both apps and launch the Agent with privileges:
   ```
   ./start_agent.sh
   ```
   Keep that terminal open: closing it ends the privileged session.

### Why the script?

Calling another app's functions needs `android.permission.EXECUTE_APP_FUNCTIONS`, which only
system assistants hold. Like Google's Testing Agent, the script starts the app with
`adb shell am instrument`, and `ShellIdentityInstrumentation` adopts the shell's permission
identity. On API 37+ it also adds the app to the AppFunctions allowlist.
Opening the Agent from its launcher icon will show a "Missing EXECUTE_APP_FUNCTIONS" banner.

### Check without any agent

```
adb shell cmd app_function list-app-functions --package com.ericampire.demo.garage
adb shell cmd app_function execute-app-function --package com.ericampire.demo.garage \
  --function 'com.ericampire.demo.garage.functions.BaseGarageAppFunctionService#getVehicleStatus' \
  --parameters '{"vehicleId": "jet-ski"}'
```
The function id printed by `list-app-functions` is the one to use if it differs.

## Demo script (about 5 minutes)

Put Garage and Agent side by side (split screen) so the audience sees Garage update.

| # | Prompt | What happens | Point for the talk |
|---|---|---|---|
| 1 | *Which vehicles do I have?* | `listVehicles()` | Discovery: the agent found the tool from its KDoc alone |
| 2 | *Lock my jet ski* | `listVehicles()` → `setVehicleLock("jet-ski", true)` | Operational pattern: name → id, then the action. Garage's chip flips to Locked |
| 3 | *Get my jet ski ready for Saturday* | `getVehicleStatus` → `listReminders` → 2–3 × `addReminder` (refuel, service, lock) | The moment: one sentence, several calls, reasoning on real app data |
| 4 | *Is anything overdue on my vehicles?* | Several `getVehicleStatus` | Reads and summarizes across items |
| 5 | *Check my submarine* | `listVehicles()` and no match, or `getVehicleStatus("submarine")` → `AppFunctionElementNotFoundException` | Errors are messages for the model: it asks which vehicle you mean |

Tap **Reset demo** in Garage between rehearsals, and **New chat** in the Agent.

## Code map

```
garage/
  functions/BaseGarageAppFunctionService.kt  ← the AppFunctions (KDoc = prompt)
  functions/Models.kt                        ← @AppFunctionSerializable types
  data/GarageRepository.kt                   ← shared state: UI + service, same process
  res/xml/app_metadata.xml                   ← app-level instructions for agents
agent/
  appfunctions/AppFunctionGateway.kt         ← searchAppFunctions, states, executeAppFunction
  appfunctions/ClaudeToolConverter.kt        ← AppFunctionMetadata → Claude tool JSON schema
  appfunctions/InputToAppFunctionData.kt     ← model JSON → AppFunctionData (from Google's agent)
  appfunctions/AppFunctionDataToJson.kt      ← AppFunctionData → JSON (from Google's agent)
  AgentLoop.kt                               ← tool-use loop, max 8 steps
  llm/ClaudeClient.kt                        ← Messages API over OkHttp
  ShellIdentityInstrumentation.kt            ← privileged launch (from Google's agent)
start_agent.sh                               ← build, install, privileged launch
```

## Versions and things to check on first build

- Garage uses `androidx.appfunctions` **1.0.0-rc01** (released, same as Google's ChatApp).
- Agent uses **1.1.0-SNAPSHOT** from the same androidx.dev snapshot build as Google's Testing
  Agent, because discovery/execution APIs (`searchAppFunctions`, `getAppFunctionStates`,
  `resolveAppFunctionAppMetadata`) are taken from that code. If a newer release ships them,
  switch `appfunctionsAgent` in `gradle/libs.versions.toml` to it.
- This code was written against Google's samples but **not compiled here** (no Android SDK in
  the environment). Expect a few fixes on first build, most likely around API names that moved
  between rc01 and the snapshot.
- `app_metadata.xml` sets both `appfn:description` (1.0.x) and `appfn:instructions` (newer).
- On API 37.2+, Google's agent wraps calls in an `AppInteractionSession` (user consent).
  This demo calls `executeAppFunction(request)` directly: use an API 36 or 37.0 image.

## Next step: Gemini Nano on device

`AgentLoop` only needs a model that returns tool calls. To compare with an on-device model,
add a second client backed by ML Kit GenAI (Prompt API function calling or `AgentRunner`,
available through the AICore developer preview) and switch between the two in the UI.

## Credits

`ShellIdentityInstrumentation.kt`, `InputToAppFunctionData.kt`, `AppFunctionDataToJson.kt`,
`start_agent.sh` and the type mapping in `ClaudeToolConverter.kt` are adapted from
[github.com/android/appfunctions](https://github.com/android/appfunctions) (Apache 2.0).
