//! Linux baseline: rootless Podman. Security depends on the host.
use crate::Result;
use std::process::{Command, Output};

pub const RUN_LABEL: &str = "io.spinup.run";

pub fn check_image(image: &str) -> Result<()> {
    let err = || "image must be NAME@sha256:<64 lowercase hex digits>".to_string();
    let (name, digest) = image.split_once("@sha256:").ok_or_else(err)?;
    let name_ok = name.starts_with(|c: char| c.is_ascii_alphanumeric())
        && name
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || "./:-_".contains(c));
    let digest_ok =
        digest.len() == 64 && digest.chars().all(|c| matches!(c, '0'..='9' | 'a'..='f'));
    if name_ok && digest_ok {
        Ok(())
    } else {
        Err(err())
    }
}

pub fn name(run_id: &str) -> String {
    format!("spinup-{run_id}")
}

/// Arguments for `podman create`. The image entrypoint is replaced by the approved command.
pub fn create_args(
    run_id: &str,
    image: &str,
    command: &str,
    args: &[String],
) -> Result<Vec<String>> {
    check_image(image)?;
    let mut a: Vec<String> = [
        "create",
        "--pull=never",
        "--network=none",
        "--read-only",
        "--read-only-tmpfs=false",
        "--image-volume=ignore",
        "--user=65534:65534",
        "--cap-drop=all",
        "--security-opt=no-new-privileges",
        "--http-proxy=false",
    ]
    .map(String::from)
    .to_vec();
    a.push(format!("--name={}", name(run_id)));
    a.push(format!("--label={RUN_LABEL}={run_id}"));
    a.push(format!("--entrypoint=[{}]", json_string(command)));
    a.push(image.into());
    a.extend_from_slice(args);
    Ok(a)
}

fn json_string(s: &str) -> String {
    let mut o = String::from("\"");
    for c in s.chars() {
        match c {
            '"' | '\\' => o.extend(['\\', c]),
            c if c < ' ' => o.push_str(&format!("\\u{:04x}", c as u32)),
            c => o.push(c),
        }
    }
    o.push('"');
    o
}

pub struct Podman(pub String);

impl Podman {
    fn output(&self, args: &[&str]) -> Result<Output> {
        Command::new(&self.0)
            .args(args)
            .output()
            .map_err(|e| format!("cannot run podman: {e}"))
    }

    fn checked(&self, args: &[&str]) -> Result<String> {
        let o = self.output(args)?;
        if !o.status.success() {
            return Err(format!(
                "podman {}: {}",
                args[0],
                String::from_utf8_lossy(&o.stderr).trim()
            ));
        }
        Ok(String::from_utf8_lossy(&o.stdout).trim().to_string())
    }

    pub fn require_rootless(&self) -> Result<()> {
        match self
            .checked(&["info", "--format", "{{.Host.Security.Rootless}}"])?
            .as_str()
        {
            "true" => Ok(()),
            _ => Err(
                "the linux profile requires rootless Podman; run spinup as a normal user".into(),
            ),
        }
    }

    pub fn create(&self, args: &[String]) -> Result<()> {
        let args: Vec<&str> = args.iter().map(String::as_str).collect();
        self.checked(&args).map(drop)
    }

    /// Start attached; stdout and stderr go straight to the caller's terminal.
    pub fn start(&self, run_id: &str) -> Result<i32> {
        let n = name(run_id);
        Command::new(&self.0)
            .args(["start", "--attach", &n])
            .status()
            .map_err(|e| format!("cannot run podman: {e}"))?
            .code()
            .ok_or_else(|| "podman was terminated by a signal".into())
    }

    /// Idempotent. Removes only a container whose label proves this run owns it.
    pub fn remove(&self, run_id: &str) -> Result<()> {
        let n = name(run_id);
        let exists = self.output(&["container", "exists", &n])?;
        match exists.status.code() {
            Some(1) => return Ok(()),
            Some(0) => {}
            _ => return Err(format!("cannot determine whether {n} exists; leaving it")),
        }
        let format = format!("{{{{index .Config.Labels \"{RUN_LABEL}\"}}}}");
        let owner = self.checked(&["container", "inspect", "--format", &format, &n])?;
        if owner != run_id {
            return Err(format!(
                "{n} exists but is not labelled for this run; leaving it"
            ));
        }
        self.checked(&["rm", "--force", "--volumes", &n]).map(drop)
    }
}
