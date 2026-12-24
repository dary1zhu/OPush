use std::io::{self, Cursor, Read, Write};
use std::os::unix::net::UnixStream;
use std::time::Duration;

use crate::config::OwnedSpoofProps;

pub const MAGIC: [u8; 4] = *b"MPZK";
pub const VERSION: u16 = 2;
pub const MAX_FRAME: u32 = 65536;
pub const QUERY: u16 = 1;
pub const RESPONSE: u16 = 2;
pub const STATUS_OK: u8 = 0;
pub const STATUS_REJECTED: u8 = 1;
const FLAG_OBSERVE: u8 = 1;

#[derive(Debug, Eq, PartialEq)]
pub enum QueryResponse {
    Skip,
    Hook {
        observe: bool,
        props: OwnedSpoofProps,
    },
}

pub fn configure(stream: &UnixStream) -> io::Result<()> {
    stream.set_read_timeout(Some(Duration::from_secs(2)))?;
    stream.set_write_timeout(Some(Duration::from_secs(2)))?;
    Ok(())
}

pub fn write_frame(stream: &mut UnixStream, kind: u16, payload: &[u8]) -> io::Result<()> {
    if payload.len() > MAX_FRAME as usize {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "frame too large",
        ));
    }
    let mut header = [0u8; 16];
    header[0..4].copy_from_slice(&MAGIC);
    header[4..6].copy_from_slice(&VERSION.to_be_bytes());
    header[6..8].copy_from_slice(&kind.to_be_bytes());
    header[8..12].copy_from_slice(&(payload.len() as u32).to_be_bytes());
    stream.write_all(&header)?;
    stream.write_all(payload)?;
    stream.flush()
}

pub fn read_frame(stream: &mut UnixStream) -> io::Result<(u16, Vec<u8>)> {
    let mut header = [0u8; 16];
    stream.read_exact(&mut header)?;
    if header[0..4] != MAGIC {
        return Err(io::Error::new(io::ErrorKind::InvalidData, "bad magic"));
    }
    if u16::from_be_bytes([header[4], header[5]]) != VERSION {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "unsupported version",
        ));
    }
    let length = u32::from_be_bytes([header[8], header[9], header[10], header[11]]);
    if length > MAX_FRAME {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "frame too large",
        ));
    }
    let mut payload = vec![0u8; length as usize];
    stream.read_exact(&mut payload)?;
    Ok((u16::from_be_bytes([header[6], header[7]]), payload))
}

pub fn encode_query(package: &str, process: &str) -> Vec<u8> {
    format!("{package}\n{process}").into_bytes()
}

pub fn decode_query(payload: &[u8]) -> io::Result<(&str, &str)> {
    let text = std::str::from_utf8(payload)
        .map_err(|_| io::Error::new(io::ErrorKind::InvalidData, "query is not utf8"))?;
    let mut lines = text.splitn(2, '\n');
    let package = lines.next().unwrap_or("").trim();
    let process = lines.next().unwrap_or("").trim();
    if package.is_empty() || process.is_empty() {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "missing identity",
        ));
    }
    Ok((package, process))
}

fn write_str(out: &mut Vec<u8>, s: &str) -> io::Result<()> {
    let len = u16::try_from(s.len())
        .map_err(|_| io::Error::new(io::ErrorKind::InvalidInput, "string too long"))?;
    out.extend_from_slice(&len.to_be_bytes());
    out.extend_from_slice(s.as_bytes());
    Ok(())
}

fn write_pairs(out: &mut Vec<u8>, pairs: &[(String, String)]) -> io::Result<()> {
    let count = u16::try_from(pairs.len())
        .map_err(|_| io::Error::new(io::ErrorKind::InvalidInput, "too many properties"))?;
    out.extend_from_slice(&count.to_be_bytes());
    for (k, v) in pairs {
        write_str(out, k)?;
        write_str(out, v)?;
    }
    Ok(())
}

fn read_str(cursor: &mut Cursor<&[u8]>) -> io::Result<String> {
    let mut len_buf = [0u8; 2];
    cursor.read_exact(&mut len_buf)?;
    let len = u16::from_be_bytes(len_buf) as usize;
    let remaining = cursor
        .get_ref()
        .len()
        .saturating_sub(cursor.position() as usize);
    if len > remaining {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "truncated string",
        ));
    }
    let mut buf = vec![0u8; len];
    cursor.read_exact(&mut buf)?;
    String::from_utf8(buf).map_err(|_| io::Error::new(io::ErrorKind::InvalidData, "invalid utf8"))
}

fn read_pairs(cursor: &mut Cursor<&[u8]>) -> io::Result<Vec<(String, String)>> {
    let mut count_buf = [0u8; 2];
    cursor.read_exact(&mut count_buf)?;
    let count = u16::from_be_bytes(count_buf) as usize;
    let remaining = cursor
        .get_ref()
        .len()
        .saturating_sub(cursor.position() as usize);
    if count > remaining / 4 {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "truncated pairs",
        ));
    }
    let mut out = Vec::with_capacity(count);
    for _ in 0..count {
        out.push((read_str(cursor)?, read_str(cursor)?));
    }
    Ok(out)
}

pub fn encode_response(response: &QueryResponse) -> io::Result<Vec<u8>> {
    match response {
        QueryResponse::Skip => Ok(vec![STATUS_REJECTED]),
        QueryResponse::Hook { observe, props } => {
            let mut out = Vec::new();
            out.push(STATUS_OK);
            out.push(if *observe { FLAG_OBSERVE } else { 0 });
            write_pairs(&mut out, &props.system_properties)?;
            write_pairs(&mut out, &props.build_properties)?;
            write_pairs(&mut out, &props.build_version_properties)?;
            Ok(out)
        }
    }
}

pub fn decode_response(payload: &[u8]) -> io::Result<QueryResponse> {
    match payload {
        [STATUS_REJECTED] => Ok(QueryResponse::Skip),
        [STATUS_OK, flags, rest @ ..] => {
            if (flags & !FLAG_OBSERVE) != 0 {
                return Err(io::Error::new(io::ErrorKind::InvalidData, "unknown flags"));
            }
            let mut cursor = Cursor::new(rest);
            let system_properties = read_pairs(&mut cursor)?;
            let build_properties = read_pairs(&mut cursor)?;
            let build_version_properties = read_pairs(&mut cursor)?;
            if cursor.position() as usize != rest.len() {
                return Err(io::Error::new(
                    io::ErrorKind::InvalidData,
                    "trailing bytes",
                ));
            }
            Ok(QueryResponse::Hook {
                observe: (flags & FLAG_OBSERVE) != 0,
                props: OwnedSpoofProps {
                    system_properties,
                    build_properties,
                    build_version_properties,
                },
            })
        }
        _ => Err(io::Error::new(io::ErrorKind::InvalidData, "bad response")),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn query_round_trip() {
        let encoded = encode_query("com.example.app", "com.example.app:push");
        assert_eq!(
            decode_query(&encoded).unwrap(),
            ("com.example.app", "com.example.app:push")
        );
    }

    #[test]
    fn response_round_trip() {
        assert_eq!(
            decode_response(&encode_response(&QueryResponse::Skip).unwrap()).unwrap(),
            QueryResponse::Skip
        );

        let hook = QueryResponse::Hook {
            observe: true,
            props: OwnedSpoofProps {
                system_properties: vec![("ro.product.model".to_owned(), "PLP110".to_owned())],
                build_properties: vec![("BRAND".to_owned(), "OPPO".to_owned())],
                build_version_properties: vec![],
            },
        };
        assert_eq!(decode_response(&encode_response(&hook).unwrap()).unwrap(), hook);
    }

    #[test]
    fn rejects_invalid_responses() {
        assert!(decode_response(&[STATUS_OK, 0x02]).is_err());
        let mut with_trailing = encode_response(&QueryResponse::Hook {
            observe: false,
            props: OwnedSpoofProps::default(),
        })
        .unwrap();
        with_trailing.push(0x00);
        assert!(decode_response(&with_trailing).is_err());
    }

    #[test]
    fn rejects_oversized_payload() {
        let (left, _right) = UnixStream::pair().unwrap();
        let mut left = left;
        assert!(write_frame(&mut left, QUERY, &vec![0; MAX_FRAME as usize + 1]).is_err());
    }
}
