/* Own source only. Packaging an ARM64 library preserves the runtime process ABI across reboots. */
int mcs_runtime_abi(void) {
    return 64;
}
