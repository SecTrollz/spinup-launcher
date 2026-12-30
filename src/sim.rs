//! SIMULATOR of the module protocol. It runs in this process, on the same host,
//! executes nothing and provides NO isolation. It exists to test the protocol.
use crate::auth::{self, Gate, Outcome, Signer};
use crate::ipc::{Signed, Transport};
use crate::Result;

pub const LABEL: &str = "SIMULATION - no hardware isolation, nothing is executed";

pub struct Module {
    gate: Gate,
    run_key: Option<Signer>,
    certificate: Signed,
}

pub struct Challenge {
    pub run_id: [u8; 16],
    pub nonce: [u8; 32],
    /// The run public key, signed by the module's device key.
    pub certificate: Signed,
}

impl Module {
    pub fn begin(
        device: &Signer,
        approver: Vec<u8>,
        workload: &str,
        allowed: Vec<Vec<String>>,
    ) -> Result<Self> {
        let gate = Gate::new(workload, allowed, approver)?;
        let run_key = Signer::generate()?;
        let body = run_key.public_key();
        let signature = device.sign(&auth::run_key_statement(&gate.run_id, &body))?;
        Ok(Self {
            gate,
            run_key: Some(run_key),
            certificate: Signed { body, signature },
        })
    }

    pub fn challenge(&self) -> Challenge {
        Challenge {
            run_id: self.gate.run_id,
            nonce: self.gate.nonce,
            certificate: self.certificate.clone(),
        }
    }
}

impl Transport for Module {
    fn exchange(&mut self, m: Signed) -> Result<Signed> {
        let q = self.gate.admit(&m.body, &m.signature, crate::now()?)?;
        // The run key is retired as soon as it has signed this run's one result.
        let key = self.run_key.take().ok_or("run is closed")?;
        let body = Outcome {
            run_id: q.run_id,
            request_hash: q.hash(),
            exit_code: 0,
            output: format!("{LABEL}: would run {} {:?}", q.command, q.arguments).into_bytes(),
        }
        .encode();
        let signature = key.sign(&body)?;
        Ok(Signed { body, signature })
    }
}

/// Broker-side check: trusted device key -> run key -> result bound to the exact request.
pub fn verify_result(
    device_key: &[u8],
    c: &Challenge,
    request: &auth::Request,
    reply: &Signed,
) -> Result<Outcome> {
    let statement = auth::run_key_statement(&c.run_id, &c.certificate.body);
    auth::verify(device_key, &statement, &c.certificate.signature)?;
    auth::verify(&c.certificate.body, &reply.body, &reply.signature)?;
    let out = Outcome::decode(&reply.body)?;
    if out.run_id != c.run_id || request.run_id != c.run_id || out.request_hash != request.hash() {
        return Err("result is not bound to this run and request".into());
    }
    Ok(out)
}
