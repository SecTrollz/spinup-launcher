//! Transport abstraction. Everything a transport carries is untrusted.
use crate::Result;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Signed {
    pub body: Vec<u8>,
    pub signature: Vec<u8>,
}

/// Delivery only. A transport never authorizes anything.
pub trait Transport {
    fn exchange(&mut self, message: Signed) -> Result<Signed>;
}
