use spinup::auth::*;
use spinup::ipc::{Signed, Transport};
use spinup::{config, container, now, run::*, sim};

fn argv(s: &str) -> Vec<String> {
    s.split(' ').map(String::from).collect()
}

fn request(run_id: [u8; 16], nonce: [u8; 32], at: u64) -> Request {
    Request {
        run_id,
        nonce,
        issued_at: at,
        expires_at: at + 60,
        workload_id: "w".into(),
        command: "echo".into(),
        arguments: vec!["hi".into()],
    }
}

fn sign(k: &Signer, q: &Request) -> Signed {
    let body = q.encode();
    let signature = k.sign(&body).unwrap();
    Signed { body, signature }
}

/// Same vector as tests/java/VectorTest.java.
#[test]
fn golden_encoding() {
    let q = request([1; 16], [2; 32], 1000);
    assert_eq!(
        spinup::hex(&q.hash()),
        include_str!("vectors/request.sha256").trim()
    );
    assert_eq!(Request::decode(&q.encode()).unwrap(), q);
}

#[test]
fn rejects_malformed() {
    let good = request([1; 16], [2; 32], 1000).encode();
    for n in 0..good.len() {
        assert!(Request::decode(&good[..n]).is_err(), "truncated at {n}");
    }
    let mut extra = good.clone();
    extra.push(0);
    assert!(Request::decode(&extra).is_err());
    let mut huge = good;
    huge[0] = 0xff;
    assert!(Request::decode(&huge).is_err());
}

#[test]
fn hostile_transport() {
    let (device, approver, attacker) = (
        Signer::generate().unwrap(),
        Signer::generate().unwrap(),
        Signer::generate().unwrap(),
    );
    let new =
        || sim::Module::begin(&device, approver.public_key(), "w", vec![argv("echo hi")]).unwrap();
    let mut m = new();
    let c = m.challenge();
    let t = now().unwrap();
    let q = request(c.run_id, c.nonce, t);
    let good = sign(&approver, &q);

    for i in 0..good.body.len() {
        let mut altered = good.clone();
        altered.body[i] ^= 1;
        assert!(m.exchange(altered).is_err(), "altered byte {i}");
    }
    assert!(m.exchange(sign(&attacker, &q)).is_err(), "wrong signer");
    let with = |f: &dyn Fn(&mut Request)| {
        let mut x = q.clone();
        f(&mut x);
        sign(&approver, &x)
    };
    assert!(
        m.exchange(with(&|x| x.arguments = argv("other"))).is_err(),
        "policy"
    );
    assert!(
        m.exchange(with(&|x| x.expires_at = x.issued_at + MAX_TTL + 1))
            .is_err(),
        "ttl"
    );
    assert!(
        m.exchange(with(&|x| {
            x.issued_at -= 120;
            x.expires_at -= 120
        }))
        .is_err(),
        "stale"
    );
    assert!(
        m.exchange(with(&|x| {
            x.issued_at += 120;
            x.expires_at += 120
        }))
        .is_err(),
        "future"
    );
    assert!(
        m.exchange(with(&|x| x.workload_id = "z".into())).is_err(),
        "workload"
    );
    assert!(
        new().exchange(good.clone()).is_err(),
        "other run or restarted module"
    );

    let reply = m.exchange(good.clone()).unwrap();
    assert!(m.exchange(good).is_err(), "replay");
    let d = device.public_key();
    sim::verify_result(&d, &c, &q, &reply).unwrap();
    let mut bad = reply.clone();
    *bad.body.last_mut().unwrap() ^= 1;
    assert!(
        sim::verify_result(&d, &c, &q, &bad).is_err(),
        "altered result"
    );
    let mut other = q.clone();
    other.arguments = argv("x");
    assert!(
        sim::verify_result(&d, &c, &other, &reply).is_err(),
        "mismatched request"
    );
    assert!(
        sim::verify_result(&attacker.public_key(), &c, &q, &reply).is_err(),
        "untrusted device"
    );
}

/// A signature produced by the Java code verifies in Rust.
#[test]
fn java_signature_verifies() {
    let lines: Vec<Vec<u8>> = include_str!("vectors/java_signature.hex")
        .lines()
        .map(|l| {
            (0..l.len())
                .step_by(2)
                .map(|i| u8::from_str_radix(&l[i..i + 2], 16).unwrap())
                .collect()
        })
        .collect();
    verify(
        &lines[0],
        &request([1; 16], [2; 32], 1000).encode(),
        &lines[1],
    )
    .unwrap();
}

#[test]
fn images_and_config() {
    let ok = format!("docker.io/library/alpine@sha256:{}", "a".repeat(64));
    container::check_image(&ok).unwrap();
    for bad in [
        "alpine",
        "alpine:latest",
        "-x@sha256:00",
        &ok.to_uppercase(),
    ] {
        assert!(container::check_image(bad).is_err(), "{bad}");
    }
    config::parse(&format!("[workload a]\nimage = {ok}\nallow = echo hi")).unwrap();
    for bad in [
        "",
        "[workload a]",
        "image = x",
        "[workload a]\nimage = alpine\nallow = x",
    ] {
        assert!(config::parse(bad).is_err(), "{bad}");
    }
}

#[test]
fn lifecycle_and_cleanup_ownership() {
    let dir = std::env::temp_dir().join(format!(
        "spinup-test-{}",
        spinup::hex(&spinup::random::<8>().unwrap())
    ));
    let store = Store(dir.clone());
    let id = "0".repeat(32);
    let mut r = store.create(&id).unwrap();
    assert!(r.advance(State::Running).is_err());
    r.advance(State::AwaitingApproval).unwrap();
    assert!(
        store.claim(&id).unwrap().is_none(),
        "live run must not be claimed"
    );
    drop(r);
    store.claim(&id).unwrap().unwrap().delete().unwrap();
    assert!(store.claim(&id).unwrap().is_none());
    assert!(store.claim("../x").is_err());
    std::fs::remove_dir_all(dir).unwrap();
}
