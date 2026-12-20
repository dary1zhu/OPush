# Private native inputs for the local Release preview

Release contains no original MCS DEX/APK. The four original local oracle DEX files
are preserved in ignored `local-samples/dex-oracle/`, outside Release resources.

| File | Use |
| --- | --- |
| `libheytap_mcs_cipheralgo_fixed.so` | Pinned native provider input getters through owned JNI declarations |
| `libmmkv.so` | Temporarily retained for rollback compatibility; no Release Java path calls it |
| `session-public.der` | Pinned RSA public key for owned session-envelope generation |

All three files remain private and ignored by Git. `ReleaseRuntime` validates
hashes and installs them into private storage. Keeping the cipher library retains
the OEM provider-authentication dependency. This is not an independent/public
redistribution claim. See `docs/DEX_FREE_RELEASE.md` for validation and limitations.
