use std::collections::HashMap;
use std::sync::{Mutex, PoisonError};
use std::time::{Duration, Instant};

pub const MAX_ATTEMPTS: u32 = 10;
const REFILL_INTERVAL: Duration = Duration::from_secs(60);

/// Allows [`MAX_ATTEMPTS`] sign-ins in a row for each user, then one per [`REFILL_INTERVAL`].
/// Not per IP address: behind a proxy it is only known from a header, which clients can fake when
/// the server is exposed directly.
#[derive(Default)]
pub struct LoginLimiter {
    /// When each user has all their attempts back
    full_at: Mutex<HashMap<String, Instant>>,
}

impl LoginLimiter {
    /// Uses up an attempt, or returns how long until the next one. Only call it for existing
    /// users, or the map could grow without limit.
    pub fn try_acquire(&self, user_id: &str) -> Result<(), Duration> {
        self.try_acquire_at(user_id, Instant::now())
    }

    pub fn reset(&self, user_id: &str) {
        self.full_at
            .lock()
            .unwrap_or_else(PoisonError::into_inner)
            .remove(user_id);
    }

    fn try_acquire_at(&self, user_id: &str, now: Instant) -> Result<(), Duration> {
        let mut full_at = self.full_at.lock().unwrap_or_else(PoisonError::into_inner);
        let next = full_at.get(user_id).map_or(now, |at| (*at).max(now)) + REFILL_INTERVAL;
        let excess = (next - now).saturating_sub(REFILL_INTERVAL * MAX_ATTEMPTS);
        if !excess.is_zero() {
            return Err(excess);
        }
        full_at.insert(user_id.to_owned(), next);
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_limits_and_refills_each_user() {
        let limiter = LoginLimiter::default();
        let start = Instant::now();
        let at = |secs| start + Duration::from_secs(secs);

        for attempt in 0..MAX_ATTEMPTS {
            assert_eq!(limiter.try_acquire_at("alice", start), Ok(()), "{attempt}");
        }
        for (user, secs, expected) in [
            ("alice", 0, Err(Duration::from_secs(60))),
            ("alice", 45, Err(Duration::from_secs(15))),
            ("bob", 45, Ok(())),
            ("alice", 60, Ok(())),
            ("alice", 60, Err(Duration::from_secs(60))),
        ] {
            assert_eq!(
                limiter.try_acquire_at(user, at(secs)),
                expected,
                "{user} {secs}"
            );
        }

        limiter.reset("alice");
        for attempt in 0..MAX_ATTEMPTS {
            assert_eq!(limiter.try_acquire_at("alice", at(60)), Ok(()), "{attempt}");
        }
    }
}
