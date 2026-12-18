use std::cmp::Ordering;
use std::error::Error;

#[derive(Debug, Eq, PartialEq)]
struct Version<'a> {
    numbers: [u64; 3],
    prerelease: Option<&'a str>,
}

impl<'a> Version<'a> {
    fn parse(value: &'a str) -> Option<Self> {
        let value = value.strip_prefix('v').unwrap_or(value);
        let (numbers, prerelease) = match value.split_once('-') {
            Some((numbers, suffix))
                if !suffix.is_empty()
                    && suffix.split('.').all(|part| {
                        !part.is_empty()
                            && part.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-')
                    }) =>
            {
                (numbers, Some(suffix))
            }
            Some(_) => return None,
            None => (value, None),
        };
        let mut parts = numbers.split('.');
        let mut next = || {
            let part = parts.next()?;
            if part.is_empty() || !part.bytes().all(|b| b.is_ascii_digit()) {
                return None;
            }
            part.parse().ok()
        };
        let numbers = [next()?, next()?, next()?];
        if parts.next().is_some() {
            return None;
        }
        Some(Self {
            numbers,
            prerelease,
        })
    }
}

impl Ord for Version<'_> {
    fn cmp(&self, other: &Self) -> Ordering {
        self.numbers
            .cmp(&other.numbers)
            .then_with(|| match (self.prerelease, other.prerelease) {
                (None, None) => Ordering::Equal,
                (None, Some(_)) => Ordering::Greater,
                (Some(_), None) => Ordering::Less,
                (Some(a), Some(b)) => {
                    let mut a = a.split('.');
                    let mut b = b.split('.');
                    loop {
                        let order = match (a.next(), b.next()) {
                            (None, None) => return Ordering::Equal,
                            (None, Some(_)) => return Ordering::Less,
                            (Some(_), None) => return Ordering::Greater,
                            (Some(x), Some(y)) => match (x.parse::<u64>(), y.parse::<u64>()) {
                                (Ok(x), Ok(y)) => x.cmp(&y),
                                (Ok(_), Err(_)) => Ordering::Less,
                                (Err(_), Ok(_)) => Ordering::Greater,
                                (Err(_), Err(_)) => x.cmp(y),
                            },
                        };
                        if order != Ordering::Equal {
                            return order;
                        }
                    }
                }
            })
    }
}
impl PartialOrd for Version<'_> {
    fn partial_cmp(&self, other: &Self) -> Option<Ordering> {
        Some(self.cmp(other))
    }
}

pub fn check(response: &reqwest::blocking::Response, current: &str) -> Result<(), Box<dyn Error>> {
    let headers = response.headers();
    let Some(server) = headers
        .get("X-Omnia-Server-Version")
        .and_then(|v| v.to_str().ok())
    else {
        return Ok(());
    };
    let Some(minimum) = headers
        .get("X-Omnia-Min-Cli-Version")
        .and_then(|v| v.to_str().ok())
    else {
        return Ok(());
    };
    if current == "development" || server == "dev" {
        return Ok(());
    }
    let (Some(cli_version), Some(server_version), Some(min_version)) = (
        Version::parse(current),
        Version::parse(server),
        Version::parse(minimum),
    ) else {
        return Ok(());
    };
    if cli_version < min_version {
        return Err(format!("This CLI ({current}) is too old for the server (requires {minimum}). Run `omnia update`.").into());
    }
    if cli_version < server_version {
        eprintln!("A newer CLI ({server}) is available. Run `omnia update`.");
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::Version;

    #[test]
    fn compares_versions() {
        let parse = |s| Version::parse(s).unwrap();
        assert!(parse("v0.10.0") > parse("0.9.9"));
        assert!(parse("1.0.0-rc.1") < parse("1.0.0"));
        assert!(parse("1.0.0-rc.2") < parse("1.0.0-rc.10"));
        assert_eq!(parse("v1.2.3"), parse("1.2.3"));
        for invalid in ["dev", "1.2", "1.2.3-", "1.2.3.4", "1.a.3"] {
            assert!(Version::parse(invalid).is_none());
        }
    }
}
