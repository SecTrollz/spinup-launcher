# Module interface (not implemented)

Protocol: [PROTOCOL.md](PROTOCOL.md). The simulator in `src/sim.rs` tests it and is not a security boundary.

A real module must provide all of the following before module mode may be enabled:

| Area | Requirement | State |
|---|---|---|
| Secure boot | Verified firmware, with evidence bound to the device key and checked by the verifier | Not specified |
| Trusted approval | The user confirms workload identity and allowed commands on a path the phone cannot draw or inject into; the module, not the phone, enrols the approval key | **Open design dependency** |
| Policy | Stored and enforced inside the module | Simulated |
| Keys | Fresh, non-exportable key per run, retired at close | Simulated |
| Transport | Phone-carried bytes are untrusted: drop, delay, reorder, repeat, alter | Tested on the simulator |
| Interruption | Power loss ends every open run; old requests stay invalid | By design in v1 |

## Threat model

In scope: a compromised phone relaying or altering messages. Out of scope: flaws in the coprocessor, firmware, secure boot, approval mechanism or protocol, and denial of service by the phone.
