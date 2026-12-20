package com.coloros.mcs;

/** Pinned enrollment entrypoints; selecting a sample does not establish cloud compatibility. */
final class EnrollmentSample {
    final String version;
    final String builderClass;
    final String cacheClass;

    /** The runtime the release bundles as dex files instead of an OEM APK. */
    static final EnrollmentSample CURRENT = new EnrollmentSample("5.36.4", "ic.a", "cc.c");

    private EnrollmentSample(String version, String builderClass, String cacheClass) {
        this.version = version;
        this.builderClass = builderClass;
        this.cacheClass = cacheClass;
    }

    static EnrollmentSample forSha256(String sha256) {
        if (RuntimeInputsProbeActivity.APK_SHA.equals(sha256))
            return new EnrollmentSample("5.33.6", "lb.a", "fb.c");
        if ("0afd85622d57744f442a5980c353812df0a3d77a852b0fb5526407c0ded65646".equals(sha256))
            return new EnrollmentSample("5.36.4", "ic.a", "cc.c");
        throw new IllegalArgumentException("Unrecognized enrollment sample");
    }
}
