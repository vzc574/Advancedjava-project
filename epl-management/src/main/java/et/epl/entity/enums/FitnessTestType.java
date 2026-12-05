package et.epl.entity.enums;

/** MySQL ENUM column fitness_tests.test_type (Stage 16B), with the unit and whether a lower value is better. */
public enum FitnessTestType {
    SPRINT_30M("s", true),
    YO_YO("m", false),
    VERTICAL_JUMP("cm", false),
    WEIGHT("kg", false),
    BODY_FAT("%", true),
    RESTING_HR("bpm", true);

    private final String unit;
    private final boolean lowerIsBetter;

    FitnessTestType(String unit, boolean lowerIsBetter) {
        this.unit = unit;
        this.lowerIsBetter = lowerIsBetter;
    }

    public String getUnit() {
        return unit;
    }

    public boolean isLowerIsBetter() {
        return lowerIsBetter;
    }
}
