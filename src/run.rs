//! Run lifecycle and crash-safe run records.
use crate::Result;
use std::fs::{self, File, OpenOptions};
use std::io::Write;
use std::path::PathBuf;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum State {
    Created,
    AwaitingApproval,
    Authorized,
    Running,
    Completed,
    Failed,
    CleanedUp,
}

impl State {
    pub fn can_become(self, next: State) -> bool {
        use State::*;
        matches!(
            (self, next),
            (Created, AwaitingApproval)
                | (AwaitingApproval, Authorized)
                | (Authorized, Running)
                | (Running, Completed)
                | (Created | AwaitingApproval | Authorized | Running, Failed)
                | (Completed | Failed, CleanedUp)
        )
    }
}

/// A record file is locked for as long as the process that owns the run is alive,
/// so cleanup can tell a live run from an abandoned one, including after a reboot.
pub struct Record {
    pub id: String,
    pub state: State,
    path: PathBuf,
    file: File,
}

pub struct Store(pub PathBuf);

impl Store {
    pub fn default_dir() -> Result<PathBuf> {
        let base = std::env::var_os("XDG_STATE_HOME")
            .map(PathBuf::from)
            .or_else(|| std::env::var_os("HOME").map(|h| PathBuf::from(h).join(".local/state")))
            .filter(|p| p.is_absolute())
            .ok_or("no absolute HOME or XDG_STATE_HOME")?;
        Ok(base.join("spinup/runs"))
    }

    pub fn create(&self, id: &str) -> Result<Record> {
        let e = |e: std::io::Error| format!("run record: {e}");
        let mut dir = fs::DirBuilder::new();
        dir.recursive(true);
        #[cfg(unix)]
        std::os::unix::fs::DirBuilderExt::mode(&mut dir, 0o700);
        dir.create(&self.0).map_err(e)?;
        let path = self.0.join(id);
        let file = OpenOptions::new()
            .write(true)
            .create_new(true)
            .open(&path)
            .map_err(e)?;
        file.try_lock()
            .map_err(|_| "run record is already locked")?;
        let mut r = Record {
            id: id.into(),
            state: State::Created,
            path,
            file,
        };
        r.write()?;
        Ok(r)
    }

    pub fn ids(&self) -> Result<Vec<String>> {
        let entries = match fs::read_dir(&self.0) {
            Ok(e) => e,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(Vec::new()),
            Err(e) => return Err(format!("run records: {e}")),
        };
        let mut ids = Vec::new();
        for entry in entries {
            let name = entry.map_err(|e| e.to_string())?.file_name();
            if let Some(n) = name.to_str().filter(|n| valid_id(n)) {
                ids.push(n.to_string());
            }
        }
        ids.sort();
        Ok(ids)
    }

    /// `None` means the run is still owned by a live process or is already gone.
    pub fn claim(&self, id: &str) -> Result<Option<Record>> {
        if !valid_id(id) {
            return Err("invalid run id".into());
        }
        let path = self.0.join(id);
        let file = match OpenOptions::new().write(true).open(&path) {
            Ok(f) => f,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(None),
            Err(e) => return Err(format!("run record: {e}")),
        };
        if file.try_lock().is_err() {
            return Ok(None);
        }
        Ok(Some(Record {
            id: id.into(),
            state: State::Failed,
            path,
            file,
        }))
    }
}

fn valid_id(id: &str) -> bool {
    id.len() == 32 && id.chars().all(|c| c.is_ascii_hexdigit())
}

impl Record {
    fn write(&mut self) -> Result<()> {
        use std::io::{Seek, SeekFrom};
        let text = format!("{:?}\n", self.state);
        self.file
            .set_len(0)
            .and_then(|_| self.file.seek(SeekFrom::Start(0)))
            .and_then(|_| self.file.write_all(text.as_bytes()))
            .and_then(|_| self.file.sync_all())
            .map_err(|e| format!("run record: {e}"))
    }

    pub fn advance(&mut self, next: State) -> Result<()> {
        if !self.state.can_become(next) {
            return Err(format!(
                "illegal run transition {:?} -> {next:?}",
                self.state
            ));
        }
        self.state = next;
        self.write()
    }

    /// Call only after the run's resources are gone.
    pub fn delete(self) -> Result<()> {
        fs::remove_file(&self.path).map_err(|e| format!("run record: {e}"))
    }
}
