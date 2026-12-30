//! Protocol v1: canonical encoding, signatures and result binding.
//! The wire rules are specified in module/PROTOCOL.md.
use crate::Result;
use ring::signature::{self, EcdsaKeyPair, KeyPair};

pub const VERSION: u32 = 1;
pub const MAX_TTL: u64 = 300;
pub const CLOCK_SKEW: u64 = 30;
pub const MAX_FIELD: usize = 64 * 1024;
pub const MAX_ARGS: u32 = 256;

const REQUEST_TAG: &[u8] = b"spinup/request/v1";
const RESULT_TAG: &[u8] = b"spinup/result/v1";
const RUNKEY_TAG: &[u8] = b"spinup/runkey/v1";

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Request {
    pub run_id: [u8; 16],
    pub nonce: [u8; 32],
    pub issued_at: u64,
    pub expires_at: u64,
    pub workload_id: String,
    pub command: String,
    pub arguments: Vec<String>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Outcome {
    pub run_id: [u8; 16],
    pub request_hash: [u8; 32],
    pub exit_code: u32,
    pub output: Vec<u8>,
}

fn put(out: &mut Vec<u8>, field: &[u8]) {
    out.extend_from_slice(&(field.len() as u32).to_be_bytes());
    out.extend_from_slice(field);
}

struct Reader<'a>(&'a [u8]);

impl<'a> Reader<'a> {
    fn field(&mut self) -> Result<&'a [u8]> {
        if self.0.len() < 4 {
            return Err("truncated message".into());
        }
        let (len, rest) = self.0.split_at(4);
        let len = u32::from_be_bytes(len.try_into().unwrap()) as usize;
        if len > MAX_FIELD || len > rest.len() {
            return Err("bad field length".into());
        }
        let (value, rest) = rest.split_at(len);
        self.0 = rest;
        Ok(value)
    }
    fn fixed<const N: usize>(&mut self) -> Result<[u8; N]> {
        self.field()?
            .try_into()
            .map_err(|_| "wrong field size".into())
    }
    fn u32(&mut self) -> Result<u32> {
        Ok(u32::from_be_bytes(self.fixed()?))
    }
    fn u64(&mut self) -> Result<u64> {
        Ok(u64::from_be_bytes(self.fixed()?))
    }
    fn text(&mut self) -> Result<String> {
        String::from_utf8(self.field()?.to_vec()).map_err(|_| "invalid UTF-8".into())
    }
    fn tag(&mut self, want: &[u8]) -> Result<()> {
        if self.field()? != want {
            return Err("wrong message type or protocol version".into());
        }
        Ok(())
    }
    fn end(&self) -> Result<()> {
        if !self.0.is_empty() {
            return Err("trailing bytes".into());
        }
        Ok(())
    }
}

impl Request {
    pub fn encode(&self) -> Vec<u8> {
        let mut o = Vec::new();
        put(&mut o, REQUEST_TAG);
        put(&mut o, &VERSION.to_be_bytes());
        put(&mut o, &self.run_id);
        put(&mut o, &self.nonce);
        put(&mut o, &self.issued_at.to_be_bytes());
        put(&mut o, &self.expires_at.to_be_bytes());
        put(&mut o, self.workload_id.as_bytes());
        put(&mut o, self.command.as_bytes());
        put(&mut o, &(self.arguments.len() as u32).to_be_bytes());
        for a in &self.arguments {
            put(&mut o, a.as_bytes());
        }
        o
    }

    pub fn decode(bytes: &[u8]) -> Result<Self> {
        let mut r = Reader(bytes);
        r.tag(REQUEST_TAG)?;
        if r.u32()? != VERSION {
            return Err("unsupported protocol version".into());
        }
        let run_id = r.fixed()?;
        let nonce = r.fixed()?;
        let issued_at = r.u64()?;
        let expires_at = r.u64()?;
        let workload_id = r.text()?;
        let command = r.text()?;
        let count = r.u32()?;
        if count > MAX_ARGS {
            return Err("too many arguments".into());
        }
        let arguments = (0..count).map(|_| r.text()).collect::<Result<_>>()?;
        r.end()?;
        Ok(Self {
            run_id,
            nonce,
            issued_at,
            expires_at,
            workload_id,
            command,
            arguments,
        })
    }

    pub fn hash(&self) -> [u8; 32] {
        sha256(&self.encode())
    }
}

impl Outcome {
    pub fn encode(&self) -> Vec<u8> {
        let mut o = Vec::new();
        put(&mut o, RESULT_TAG);
        put(&mut o, &self.run_id);
        put(&mut o, &self.request_hash);
        put(&mut o, &self.exit_code.to_be_bytes());
        put(&mut o, &self.output);
        o
    }

    pub fn decode(bytes: &[u8]) -> Result<Self> {
        let mut r = Reader(bytes);
        r.tag(RESULT_TAG)?;
        let out = Self {
            run_id: r.fixed()?,
            request_hash: r.fixed()?,
            exit_code: r.u32()?,
            output: r.field()?.to_vec(),
        };
        r.end()?;
        Ok(out)
    }
}

pub fn run_key_statement(run_id: &[u8; 16], public_key: &[u8]) -> Vec<u8> {
    let mut o = Vec::new();
    put(&mut o, RUNKEY_TAG);
    put(&mut o, run_id);
    put(&mut o, public_key);
    o
}

pub fn sha256(data: &[u8]) -> [u8; 32] {
    ring::digest::digest(&ring::digest::SHA256, data)
        .as_ref()
        .try_into()
        .unwrap()
}

/// In-memory ECDSA P-256 key. It is never written anywhere and has no export method.
pub struct Signer(EcdsaKeyPair);

impl Signer {
    pub fn generate() -> Result<Self> {
        let rng = ring::rand::SystemRandom::new();
        let alg = &signature::ECDSA_P256_SHA256_ASN1_SIGNING;
        let doc = EcdsaKeyPair::generate_pkcs8(alg, &rng).map_err(|_| "key generation failed")?;
        EcdsaKeyPair::from_pkcs8(alg, doc.as_ref(), &rng)
            .map(Signer)
            .map_err(|_| "key loading failed".into())
    }
    pub fn public_key(&self) -> Vec<u8> {
        self.0.public_key().as_ref().to_vec()
    }
    pub fn sign(&self, message: &[u8]) -> Result<Vec<u8>> {
        self.0
            .sign(&ring::rand::SystemRandom::new(), message)
            .map(|s| s.as_ref().to_vec())
            .map_err(|_| "signing failed".into())
    }
}

pub fn verify(public_key: &[u8], message: &[u8], sig: &[u8]) -> Result<()> {
    signature::UnparsedPublicKey::new(&signature::ECDSA_P256_SHA256_ASN1, public_key)
        .verify(message, sig)
        .map_err(|_| "signature verification failed".into())
}

/// One challenge, one command. Consumed on the first request that passes every check.
pub struct Gate {
    pub run_id: [u8; 16],
    pub nonce: [u8; 32],
    pub workload_id: String,
    pub allowed: Vec<Vec<String>>,
    pub approver: Vec<u8>,
    used: bool,
}

impl Gate {
    pub fn new(workload_id: &str, allowed: Vec<Vec<String>>, approver: Vec<u8>) -> Result<Self> {
        Ok(Self {
            run_id: crate::random()?,
            nonce: crate::random()?,
            workload_id: workload_id.into(),
            allowed,
            approver,
            used: false,
        })
    }

    pub fn admit(&mut self, encoded: &[u8], sig: &[u8], now: u64) -> Result<Request> {
        verify(&self.approver, encoded, sig)?;
        let q = Request::decode(encoded)?;
        if q.run_id != self.run_id || q.workload_id != self.workload_id {
            return Err("request is for a different run or workload".into());
        }
        if self.used || q.nonce != self.nonce {
            return Err("replayed or unknown challenge".into());
        }
        if q.expires_at <= q.issued_at || q.expires_at - q.issued_at > MAX_TTL {
            return Err("invalid validity window".into());
        }
        if q.issued_at > now.saturating_add(CLOCK_SKEW) || now >= q.expires_at {
            return Err("request is stale or not yet valid".into());
        }
        let argv: Vec<&String> = std::iter::once(&q.command).chain(&q.arguments).collect();
        if !self
            .allowed
            .iter()
            .any(|a| a.iter().collect::<Vec<_>>() == argv)
        {
            return Err("command is not allowed by policy".into());
        }
        self.used = true;
        Ok(q)
    }
}
