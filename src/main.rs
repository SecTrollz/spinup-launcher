use spinup::auth::{Gate, Request, Signer, MAX_TTL};
use spinup::container::{self, Podman};
use spinup::ipc::{Signed, Transport};
use spinup::run::{Record, State, Store};
use spinup::{config, hex, now, sim, Result};
use std::process::ExitCode;

const USAGE: &str = "usage:
  spinup run --profile linux|module --image IMAGE@sha256:DIGEST [--config FILE --workload ID] -- COMMAND [ARG...]
  spinup cleanup [--run ID]
  spinup simulate -- COMMAND [ARG...]";

struct RunArgs {
    profile: String,
    image: String,
    config: Option<String>,
    workload: Option<String>,
    argv: Vec<String>,
}

fn parse_run(args: &[String]) -> Result<RunArgs> {
    let split = args
        .iter()
        .position(|a| a == "--")
        .ok_or("missing -- before COMMAND")?;
    let argv = args[split + 1..].to_vec();
    if argv.is_empty() {
        return Err("missing COMMAND".into());
    }
    let (mut profile, mut image, mut config, mut workload) = (None, None, None, None);
    let mut it = args[..split].iter();
    while let Some(flag) = it.next() {
        let slot = match flag.as_str() {
            "--profile" => &mut profile,
            "--image" => &mut image,
            "--config" => &mut config,
            "--workload" => &mut workload,
            other => return Err(format!("unknown option {other}")),
        };
        if slot.is_some() {
            return Err(format!("{flag} given twice"));
        }
        *slot = Some(
            it.next()
                .ok_or_else(|| format!("{flag} needs a value"))?
                .clone(),
        );
    }
    if config.is_some() != workload.is_some() {
        return Err("--config and --workload go together".into());
    }
    Ok(RunArgs {
        profile: profile.ok_or("--profile is required")?,
        image: image.ok_or("--image is required")?,
        config,
        workload,
        argv,
    })
}

fn run(a: RunArgs) -> Result<u8> {
    match a.profile.as_str() {
        "linux" => {}
        "module" => {
            return Err("module profile is not implemented; refusing to run (no fallback)".into())
        }
        _ => return Err("--profile must be linux or module".into()),
    }
    container::check_image(&a.image)?;

    // Without a policy file, the command typed by the user is the whole policy.
    let (workload, allowed) = match (&a.config, &a.workload) {
        (Some(path), Some(id)) => {
            let text = std::fs::read_to_string(path).map_err(|e| format!("{path}: {e}"))?;
            let w = config::parse(&text)?.into_iter().find(|w| &w.id == id);
            let w = w.ok_or("workload not found in config")?;
            if w.image != a.image {
                return Err("--image does not match the workload's configured image".into());
            }
            if !w.allow.contains(&a.argv) {
                return Err("command is not allowed by policy".into());
            }
            (w.id, w.allow)
        }
        _ => ("adhoc".to_string(), vec![a.argv.clone()]),
    };

    let podman = Podman("podman".into());
    podman.require_rootless()?;

    // Fresh per-run key, held in memory only. Host-dependent: see README.
    let key = Signer::generate()?;
    let mut gate = Gate::new(&workload, allowed, key.public_key())?;
    let id = hex(&gate.run_id);
    let store = Store(Store::default_dir()?);
    let mut record = store.create(&id)?;
    eprintln!("spinup: run {id} (linux profile: host-dependent security)");

    let result = execute(&a, &podman, &key, &mut gate, &mut record);
    if result.is_err() && record.state.can_become(State::Failed) {
        let _ = record.advance(State::Failed);
    }
    let cleanup = finish(&podman, record);
    match (result, cleanup) {
        (Ok(code), Ok(())) => Ok(code),
        (Ok(_), Err(c)) => Err(format!("cleanup failed: {c}")),
        (Err(e), Ok(())) => Err(e),
        (Err(e), Err(c)) => Err(format!("{e}; cleanup also failed: {c}")),
    }
}

fn execute(
    a: &RunArgs,
    podman: &Podman,
    key: &Signer,
    gate: &mut Gate,
    record: &mut Record,
) -> Result<u8> {
    record.advance(State::AwaitingApproval)?;
    let issued_at = now()?;
    let body = Request {
        run_id: gate.run_id,
        nonce: gate.nonce,
        issued_at,
        expires_at: issued_at + MAX_TTL,
        workload_id: gate.workload_id.clone(),
        command: a.argv[0].clone(),
        arguments: a.argv[1..].to_vec(),
    }
    .encode();
    let signature = key.sign(&body)?;
    let q = gate.admit(&body, &signature, now()?)?;
    record.advance(State::Authorized)?;

    podman.create(&container::create_args(
        &record.id,
        &a.image,
        &q.command,
        &q.arguments,
    )?)?;
    record.advance(State::Running)?;
    let code = podman.start(&record.id)?;
    record.advance(if code == 0 {
        State::Completed
    } else {
        State::Failed
    })?;
    u8::try_from(code).map_err(|_| format!("unexpected exit status {code}"))
}

/// The record is deleted only once the container is confirmed gone.
fn finish(podman: &Podman, mut record: Record) -> Result<()> {
    podman.remove(&record.id)?;
    record.advance(State::CleanedUp)?;
    record.delete()
}

fn cleanup(only: Option<&str>) -> Result<u8> {
    let store = Store(Store::default_dir()?);
    let ids = match only {
        Some(id) => vec![id.to_string()],
        None => store.ids()?,
    };
    let podman = Podman("podman".into());
    let mut failed = 0;
    for id in ids {
        match store.claim(&id) {
            Ok(Some(record)) => match finish(&podman, record) {
                Ok(()) => println!("cleaned {id}"),
                Err(e) => {
                    eprintln!("spinup: {id}: {e}");
                    failed += 1;
                }
            },
            Ok(None) => println!("skipped {id} (running or already gone)"),
            Err(e) => {
                eprintln!("spinup: {id}: {e}");
                failed += 1;
            }
        }
    }
    if failed > 0 {
        return Err(format!("{failed} run(s) could not be cleaned up"));
    }
    Ok(0)
}

fn simulate(argv: &[String]) -> Result<u8> {
    let (command, arguments) = argv.split_first().ok_or("missing COMMAND")?;
    let (device, approver) = (Signer::generate()?, Signer::generate()?);
    let mut module = sim::Module::begin(
        &device,
        approver.public_key(),
        "simulated",
        vec![argv.to_vec()],
    )?;
    let c = module.challenge();
    let issued_at = now()?;
    let request = Request {
        run_id: c.run_id,
        nonce: c.nonce,
        issued_at,
        expires_at: issued_at + 60,
        workload_id: "simulated".into(),
        command: command.clone(),
        arguments: arguments.to_vec(),
    };
    let body = request.encode();
    let signature = approver.sign(&body)?;
    let reply = module.exchange(Signed { body, signature })?;
    let out = sim::verify_result(&device.public_key(), &c, &request, &reply)?;
    println!("{}", String::from_utf8_lossy(&out.output));
    Ok(0)
}

fn main() -> ExitCode {
    let args: Vec<String> = match std::env::args_os()
        .skip(1)
        .map(|a| a.into_string())
        .collect()
    {
        Ok(a) => a,
        Err(_) => {
            eprintln!("spinup: arguments must be valid UTF-8");
            return ExitCode::from(125);
        }
    };
    let s: Vec<&str> = args.iter().map(String::as_str).collect();
    let result = match s.as_slice() {
        ["run", ..] => parse_run(&args[1..]).and_then(run),
        ["cleanup"] => cleanup(None),
        ["cleanup", "--run", id] => cleanup(Some(id)),
        ["simulate", "--", ..] => simulate(&args[2..]),
        _ => Err(USAGE.to_string()),
    };
    match result {
        Ok(code) => ExitCode::from(code),
        Err(e) => {
            eprintln!("spinup: {e}");
            ExitCode::from(125)
        }
    }
}
