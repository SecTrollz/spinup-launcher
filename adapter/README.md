# Execution adapters

An adapter runs one authorized command. It must:

1. Receive only a request that passed `Gate::admit`.
2. Refuse to start if its isolation requirements are unmet, with no fallback.
3. Own every resource it creates under the run id, recording the run before creating anything.
4. Make removal idempotent and remove only resources it can prove it owns.
5. Never pass signing keys to the workload.

Present: rootless Podman (`src/container.rs`). Planned: the module, over `ipc::Transport`.
