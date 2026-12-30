# Spinup Launcher — Ephemeral Authorized Workload

Spinup is an Android launcher and run broker for starting temporary workloads under explicit authorization.

The Android app provides the home-screen experience and coordinates runs. It is **not** the security authority. In the planned module-isolated profile, a separate secure coprocessor verifies authorization, enforces command policy, executes the workload, and authenticates results. The phone is treated as an untrusted transport and UI host.

Spinup defines two profiles:

- **Linux baseline:** Rootless Podman with restrictive container settings. It reduces exposure to ordinary host processes but **does not protect a workload from a compromised phone or host**.
- **Module-isolated:** A planned profile for a separate SIM-form-factor secure coprocessor. It is intended to keep authorization and execution outside the phone’s trust boundary.

> **Status:** The Linux baseline, the protocol, a protocol simulator and the Android launcher prototype are implemented (see [Build and use](#build-and-use)). Module-isolated execution is **not implemented**. A prototype or simulator is not evidence of hardware isolation. Do not claim host-compromise resistance until the coprocessor, firmware, independent approval path, and end-to-end verification have been implemented and independently reviewed.

## What Spinup is

Spinup combines two Android app roles:

1. **Launcher:** A focused home-screen experience for selecting workloads, choosing a profile, reviewing run status, and viewing results.
2. **Broker:** Coordinates run setup, relays requests and responses, manages lifecycle, and verifies module-authenticated results.

The broker does not decide whether a command is authorized. In module mode, that decision belongs to the coprocessor.

## Security goals

- Give each run a unique identity and fresh cryptographic credentials.
- Require authenticated, non-replayed authorization for each workload command.
- Keep private signing keys out of workloads, environment variables, CLI arguments, mounts, and logs.
- Support offline operation without remote signing services.
- Avoid network listeners.
- Scope cleanup to the current run and make it idempotent.
- Fail closed on invalid configuration, failed authentication, missing hardware, or unverifiable results.
- Clearly distinguish host-dependent container isolation from module-enforced isolation.

## Non-goals

- The Linux baseline does not defend against a compromised phone, host administrator, kernel, launcher, or container runtime.
- An Android app or background service is not a trusted execution environment.
- Android UI confirmation alone is not a trusted approval path when the phone may be compromised.
- The module-isolated profile does not claim protection against flaws in the coprocessor, firmware, secure boot, approval mechanism, or protocol.
- Spinup does not silently fall back to a weaker profile when a requested profile is unavailable.

## Architecture

```text
                         Untrusted phone boundary
┌────────────────────────────────────────────────────────────────┐
│ Android Spinup app                                                 │
│                                                                │
│  Home-screen launcher ── Run broker ── Transport ── Status UI  │
│          │                    │                         │       │
│          └──── workload selection and run lifecycle ────┘       │
└──────────────────────────────────┬─────────────────────────────┘
                                   │ untrusted messages
                                   ▼
                    ┌────────────────────────────┐
                    │ Secure coprocessor         │
                    │                            │
                    │ Trusted approval path      │
                    │ Policy + replay checks     │
                    │ Per-run key + identity     │
                    │ Protected workload runtime │
                    │ Authenticated results      │
                    └────────────────────────────┘
```

The phone may relay, delay, reorder, drop, or alter messages. The module must validate requests and authenticate results without relying on the phone to enforce security policy.

## Profiles

### Android launcher

The app provides a user-facing entry point for workloads and runs. Its responsibilities are:

- List available workloads and their declared requirements.
- Let the user select a profile and prepare a run request.
- Display the profile’s security limitations before starting.
- Relay messages between the user interface and the selected execution backend.
- Track run state and show authenticated results only after verification.
- Report failures clearly, including when a result cannot be verified.

The app must not claim that a workload is secure merely because it was started from the Spinup launcher.

### Linux baseline

The baseline runs a workload in rootless Podman. It is intended to reduce unnecessary access to the host, not to withstand a compromised host.

The launcher should configure the container with:

- No network namespace connectivity.
- A read-only root filesystem.
- A non-root user.
- All Linux capabilities dropped.
- Privilege escalation disabled.
- An image reference pinned to an immutable digest.
- Only explicitly approved, run-scoped resources.

The host remains part of the trusted computing base for this profile. A compromised host may inspect or alter the launcher, workload, inputs, outputs, or runtime state. Results from this profile are not independently trustworthy against a compromised host.

### Module-isolated profile

Module mode targets a **separate SIM-form-factor secure coprocessor**, not a conventional carrier eSIM. The coprocessor is the authority for authorization, execution, and result authentication.

It requires:

- Secure boot and verified firmware.
- A fresh, non-exportable signing key for every run.
- Module-side enforcement of command policy and protocol checks.
- A trusted approval path independent of the phone UI.
- Results authenticated and bound to both the run identity and exact request.
- No automatic fallback to Linux mode.

If the module, approval path, or verification step is unavailable, the run must fail rather than continue with weaker protections.

## Trusted approval

In module mode, approval must not depend solely on Android’s display or input. A compromised phone could misrepresent the workload or command being approved.

The independent approval path must let the user confirm the relevant workload identity and allowed command policy through a trusted mechanism outside the phone UI. The exact mechanism is a design dependency and must be specified before module mode can be considered implemented.

## Authorization protocol

An authorization request contains:

```text
protocol_version
run_id
nonce
issued_at
expires_at
workload_id
command
arguments
```

The protocol must define a canonical encoding before signatures are generated or verified. The signature must cover every field that affects authorization, including the command and arguments.

The module must independently:

1. Validate the protocol version and encoding.
2. Confirm the request belongs to the active run and approved workload.
3. Verify the signature and approved command policy.
4. Check request freshness and expiry.
5. Reject reused challenges or requests.
6. Execute only after all checks pass.
7. Bind the authenticated result to the run identity and request.

The protocol specification must define challenge generation, expiry bounds, replay-state handling, canonicalization, and error behavior. Interrupted runs must not make old requests valid again.

### Key handling

- Private signing keys must never be given to workloads or placed in environment variables, command-line arguments, mounts, or logs.
- In module mode, the module generates and retains the private key within its protected boundary.
- The Android app may relay public protocol data but must not possess the module’s private key.
- Any Linux-profile key handling must be documented as host-dependent and must not be represented as protected from a compromised host.
- Run keys must be retired when a run closes. Run identities and per-run keys must not be reused.

## Run lifecycle

A run should follow an explicit lifecycle:

```text
created → awaiting approval → authorized → running → completed/failed → cleaned up
```

Cleanup must be idempotent and limited to resources owned by the current run. It must safely handle:

- Partial setup failures.
- App process termination.
- Device restart or power loss.
- Abandoned or expired authorization state.
- Container or module shutdown failures.
- Stale run-scoped resources.

Do not use broad cleanup operations that may affect unrelated runs or user data. If ownership cannot be established, fail safely and report the issue rather than deleting uncertain resources.

## CLI and Linux interface

The Linux baseline’s intended command shape is:

```text
spinup run --profile [linux|module] --image IMAGE@sha256:DIGEST -- COMMAND [ARG...]
```

The Android app may expose equivalent controls in its UI. Whether the CLI is shipped as a separate Linux tool or integrated with the Android broker is an implementation decision; the security properties must remain the same.

The interface should:

- Require an explicit profile.
- Require immutable image digests for container runs.
- Validate configuration before creating resources.
- Fail when the requested profile is unavailable.
- Avoid logging secrets or private key material.
- Return a failure state if setup, authorization, execution, result verification, or cleanup fails.

## Network and transport

Spinup does not open network listeners. Offline operation must not depend on a remote signing service.

The phone-to-module transport is not trusted. Every message received by the module must be validated as untrusted input. In module mode, transport is only a delivery mechanism; it must not become an authorization authority.

The transport and protocol should account for dropped, delayed, reordered, repeated, and altered messages.

## Threat model

### Linux baseline

**Provides:** restrictive container configuration intended to reduce access by ordinary host processes.

**Does not provide:** protection from a compromised phone, host administrator, kernel, Podman runtime, or launcher. The host may observe or alter execution and results.

### Module-isolated profile

**Intended to provide:** authorization and execution decisions outside the phone’s trust boundary; detection of invalid, stale, repeated, or policy-violating requests; detection of altered or mismatched results through result authentication.

**Depends on:** correct coprocessor hardware, secure boot, verified firmware, trusted approval, key lifecycle, protocol implementation, result verification, and recovery behavior.

These are design goals and assumptions, not claims that the planned profile already meets them.

## Failure behavior

Spinup must fail closed when:

- Configuration is missing, invalid, or inconsistent.
- A container image is not pinned to an immutable digest.
- Authentication, freshness, replay, or policy checks fail.
- Required module hardware or verified firmware is unavailable.
- Independent approval is missing or cannot be trusted.
- A result cannot be authenticated or bound to its request.
- Cleanup cannot safely identify resources belonging to the current run.

A failure must not skip authorization, accept an unverifiable result, broaden cleanup, or silently switch profiles.

## Build and use

The CLI is Rust. The app is plain Java on Android's own APIs: **no third-party libraries**, no Kotlin, no Gradle.

```sh
cargo build --release          # target/release/spinup
cargo test
sudo apt-get install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 openjdk-17-jdk-headless
sh scripts/build.sh            # build/spinup-unsigned.apk (Android 9 and newer)
```

### Signing and installing

Run `sh scripts/make-signing-key.sh` once, on your own computer. It creates your key, stores it in the
repository's `release` environment and limits that environment to `main`. Every push to `main` then
publishes a signed `spinup-launcher` artifact under Actions, after the tests and an emulator run pass.

A new key means a new app identity: uninstall older debug builds first (export your settings before).

```sh
spinup run --profile linux --image IMAGE@sha256:DIGEST -- COMMAND [ARG...]
spinup run --profile linux --image IMAGE@sha256:DIGEST --config FILE --workload ID -- COMMAND [ARG...]
spinup cleanup [--run ID]      # remove what abandoned runs left behind
spinup simulate -- COMMAND     # protocol simulator: executes nothing
```

- Run as a normal user. Images are never pulled during a run; `podman pull` them first.
- The command replaces the image's entrypoint.
- Without `--config`, the command you type is the whole policy.
- The per-run key in the Linux profile is held in the CLI's memory. It exercises the same checks as the protocol, but the same host creates and verifies it, so it is **not** independent authorization.
- Exit status is the command's own; `125` means Spinup refused or failed.

The app is a text-based home screen. **Spinup**, bottom right, opens the run broker, which lists sample workloads from `app/src/main/assets/workloads.conf`. Only the simulator runs on the phone; the Linux and module profiles fail with no fallback.

### Which apps it opens

Only Android's required apps (the list is in `Allowlist.java`) and apps signed with the phone's own
platform key. Device management apps are refused. Settings has a **Blocked apps** page that opens each
one's system page, where you can restrict its battery use, force stop or disable it.

This limits what the launcher opens. It does not stop an app that the system, a notification or
another app starts. To stop the others from running at all, use the phone's debug shell from a computer
or Termux. It disables (never deletes) everything off the list, shows the plan first, and can be undone:

```sh
python3 scripts/lockdown.py            # preview
python3 scripts/lockdown.py --apply    # disable, and save an undo file
```

It leaves on the Play Store and Play services (for updates), your keyboard, the home app and emergency apps.

### What the app is allowed to do

- **No permissions at all**, and no accessibility service. Lock, recents and notifications stay on the
  system's own buttons and gestures; uninstall is on each app's system page.
- It sees only apps that can be launched, not every installed package.
- Only the home screen can be opened by other apps.
- Taps are ignored while another app draws over it; the run screen also blocks screenshots.
- A work-profile shortcut never falls back to your personal profile.
- An imported backup is rejected whole if anything in it is unknown or out of range.

CI fails if any permission, service or exposed component is added.

## Guard: stopping apps you are not using

The launcher cannot stop other apps. `scripts/guard.sh` does, with ADB rights and
no change to the operating system:

```
adb push scripts/guard.sh /data/local/tmp/
adb shell sh /data/local/tmp/guard.sh audit     # who holds accessibility, admin, overlay, install powers
adb shell sh /data/local/tmp/guard.sh preview   # what it would and would not touch
adb shell sh /data/local/tmp/guard.sh start
adb shell sh /data/local/tmp/guard.sh status    # log of every action
adb shell sh /data/local/tmp/guard.sh stop      # restores previous settings
```

An app is force-stopped within about two minutes of leaving the screen, including
when the screen turns off, so background music and downloads stop too. A stopped
app receives no notifications until you open it. Phone, SMS, clock, keyboard,
home and Google Play services are left alone. Accessibility services and VPN apps
are not: stopping one switches its service or tunnel off until you turn it back on,
and `stop` does not turn it back on. Starting the guard needs debugging. Use a USB cable:
wireless debugging opens a network listener, which Spinup's design avoids. Data
Saver limits background data on metered networks, not Wi-Fi. The guard ends at
reboot and has to be started again.

## Repository layout

```text
src/main.rs        Linux CLI entry point and command handling
src/auth.rs        Protocol encoding, verification, and keys
src/container.rs   Rootless Podman setup and execution
src/ipc.rs         Transport abstraction
src/run.rs         Run lifecycle, identity, and cleanup records
src/config.rs      Policy file parsing and validation
src/sim.rs         Module protocol simulator (not a security boundary)
app/               Android launcher and broker UI
tests/             Protocol, hostile transport, cleanup, and Java tests
adapter/           Execution adapter requirements
module/            Coprocessor requirements, protocol, and threat model
```

Keep module requirements separate from unimplemented hardware integration. A simulator can support development, but must be clearly identified as a simulator and must not be treated as a security boundary.

## Development plan

1. **Specify the protocol:** Define canonical encoding, signature coverage, challenge lifecycle, replay handling, result binding, and failure semantics.
2. **Prototype the Android experience:** Build the home-screen launcher and broker flow against a simulator. Label the simulation clearly.
3. **Implement the Linux baseline:** Use rootless Podman and test the requested container restrictions. Document host-compromise limitations in the app and documentation.
4. **Specify the module interface:** Define secure boot evidence, trusted approval interaction, module policy, key lifecycle, transport behavior, and interruption recovery.
5. **Integrate actual hardware:** Implement module mode only against the real coprocessor and its documented security properties.
6. **Test hostile transport behavior:** Verify rejection of altered, stale, replayed, mismatched, and policy-violating requests.
7. **Review and validate:** Test cleanup and failure paths; obtain independent security review before making production claims.

## Security claims

Use precise language:

- **Linux baseline:** “Rootless container isolation with host-dependent security.”
- **Module profile before hardware validation:** “Planned hardware-isolated design.”
- **Module profile after validation:** Make claims only about protections demonstrated by the specific hardware, firmware, approval path, and reviewed implementation.

Do not call the Android app itself a trusted execution environment or imply that module mode is available before it is implemented and tested.


## License

GPL-3.0; see [LICENSE](LICENSE) and [NOTICE](NOTICE).
