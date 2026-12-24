use std::{fs, io, os::unix::net::UnixStream, sync::Once};

use android_logger::Config;
use log::{debug, error, warn, LevelFilter};

use crate::protocol::QueryResponse;

pub fn companion_handler(stream: &mut UnixStream) {
    static LOG_INIT: Once = Once::new();
    LOG_INIT.call_once(|| {
        android_logger::init_once(
            Config::default()
                .with_max_level(LevelFilter::Debug)
                .with_tag("OPlusZygiskServer"),
        );
    });

    let _ = crate::protocol::configure(stream);

    if let Err(err) = handle_query(stream) {
        error!("companion query failed: {err}");
        let fallback = crate::protocol::encode_response(&QueryResponse::Skip)
            .unwrap_or_else(|_| vec![crate::protocol::STATUS_REJECTED]);
        let _ = crate::protocol::write_frame(stream, crate::protocol::RESPONSE, &fallback);
    }
}

fn handle_query(stream: &mut UnixStream) -> io::Result<()> {
    let (kind, payload) = crate::protocol::read_frame(stream)?;
    if kind != crate::protocol::QUERY {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "unexpected request",
        ));
    }
    let (package_name, process_name) = crate::protocol::decode_query(&payload)?;

    let response = check_config(package_name, process_name)?;
    let encoded = crate::protocol::encode_response(&response)?;
    crate::protocol::write_frame(stream, crate::protocol::RESPONSE, &encoded)?;

    Ok(())
}

fn check_config(package_name: &str, process_name: &str) -> io::Result<QueryResponse> {
    let app_conf = match fs::read_to_string(crate::config::CONFIG_PATH) {
        Ok(content) => Some(content),
        Err(err) if err.kind() == io::ErrorKind::NotFound => None,
        Err(err) => return Err(err),
    };

    let spoof_on = app_conf
        .as_deref()
        .map(crate::config::parse_spoof_enabled)
        .unwrap_or(true);
    if !spoof_on {
        debug!("query pkg={package_name} process={process_name} should_hook=false reason=spoof_off");
        return Ok(QueryResponse::Skip);
    }

    if package_name == crate::config::HEYTAP_MCS_PACKAGE_NAME {
        let packages = fs::read_to_string("/data/system/packages.list")?;
        if !crate::config::use_heytap_region(&packages) {
            debug!(
                "query pkg={package_name} process={process_name} should_hook=false reason=heytap_not_selected"
            );
            return Ok(QueryResponse::Skip);
        }
        debug!("query pkg={package_name} process={process_name} should_hook=true profile=heytap_region");
        return Ok(QueryResponse::Hook {
            observe: false,
            props: crate::config::OwnedSpoofProps::from_static(
                crate::config::heytap_region_props(),
            ),
        });
    }

    let Some(content) = app_conf else {
        return Ok(QueryResponse::Skip);
    };
    if !resolve_rule(&content, package_name, process_name) {
        debug!("query pkg={package_name} process={process_name} should_hook=false");
        return Ok(QueryResponse::Skip);
    }

    let profile = crate::config::parse_profile(&content);
    let observe = crate::config::parse_observe_enabled(&content);
    let device_conf = match crate::config::load_device_config() {
        Ok(conf) => conf,
        Err(err) => {
            warn!("read {} failed: {err}", crate::config::DEVICE_CONFIG_PATH);
            None
        }
    };
    let props = crate::config::resolve_properties_owned(package_name, profile, device_conf.as_ref());
    debug!(
        "query pkg={package_name} process={process_name} should_hook=true profile={profile:?} device_conf={} observe={observe} sys={} build={} ver={}",
        device_conf.is_some(),
        props.system_properties.len(),
        props.build_properties.len(),
        props.build_version_properties.len()
    );
    Ok(QueryResponse::Hook { observe, props })
}

fn is_setting_line(line: &str) -> bool {
    let Some((key, _)) = line.split_once('=') else {
        return false;
    };
    matches!(
        key.trim().to_ascii_lowercase().as_str(),
        "profile" | "observe" | "spoof" | "auto_scan"
    )
}

fn resolve_rule(content: &str, package_name: &str, process_name: &str) -> bool {
    if !crate::config::is_managed_package(package_name) {
        return false;
    }
    let mut package_allow = false;
    let mut package_deny = false;
    let mut process_allow = false;
    let mut process_deny = false;
    for line in content.lines() {
        let line = line.trim();
        if line.is_empty() || line.starts_with('#') || is_setting_line(line) {
            continue;
        }
        let denied = line.strip_prefix('-');
        let line = denied.unwrap_or(line);
        let matched = matches_line(line, package_name, process_name);
        if !matched {
            continue;
        }
        if line.contains('|') {
            if denied.is_some() {
                process_deny = true;
            } else {
                process_allow = true;
            }
        } else if denied.is_some() {
            package_deny = true;
        } else {
            package_allow = true;
        }
    }
    if process_deny || package_deny {
        return false;
    }
    process_allow || package_allow
}

fn matches_line(line: &str, package_name: &str, process_name: &str) -> bool {
    if !crate::config::is_managed_package(package_name) {
        return false;
    }

    let line = line.trim();
    if line.is_empty() || line.starts_with('#') {
        return false;
    }

    match line.split_once('|') {
        Some((package, process)) => {
            let package = package.trim();
            let process = process.trim();
            package == package_name
                && crate::config::is_managed_package(package)
                && (process.is_empty()
                    || (process == process_name
                        && crate::config::is_valid_process_name(package, process)))
        }
        None => line == package_name && crate::config::is_managed_package(line),
    }
}

#[cfg(test)]
mod tests {
    use super::{matches_line, resolve_rule};

    #[test]
    fn package_only_matches_all_processes() {
        assert!(matches_line(
            "com.example.app",
            "com.example.app",
            "com.example.app"
        ));
        assert!(matches_line(
            "com.example.app",
            "com.example.app",
            "com.example.app:push"
        ));
    }

    #[test]
    fn process_specific_line_matches_only_that_process() {
        assert!(matches_line(
            "com.example.app|com.example.app:push",
            "com.example.app",
            "com.example.app:push",
        ));
        assert!(!matches_line(
            "com.example.app|com.example.app:push",
            "com.example.app",
            "com.example.app",
        ));
    }

    #[test]
    fn syntactically_valid_vendor_lines_match() {
        assert!(matches_line(
            "com.xiaomi.smarthome",
            "com.xiaomi.smarthome",
            "com.xiaomi.smarthome"
        ));
        assert!(matches_line(
            "com.android.settings",
            "com.android.settings",
            "com.android.settings"
        ));
    }

    #[test]
    fn deny_rule_wins_over_allow_rule() {
        assert!(!resolve_rule(
            "com.example.app\n-com.example.app|com.example.app:push",
            "com.example.app",
            "com.example.app:push"
        ));
        assert!(resolve_rule(
            "com.example.app\n-com.example.app|com.example.app:other",
            "com.example.app",
            "com.example.app:push"
        ));
    }

    #[test]
    fn ignores_settings_lines_case_insensitively() {
        assert!(resolve_rule(
            "Profile=find_n6\nspoof = on\nobserve=true\nauto_scan=false\ncom.example.app",
            "com.example.app",
            "com.example.app"
        ));
    }
}
