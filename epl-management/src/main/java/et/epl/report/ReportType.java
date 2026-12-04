package et.epl.report;

/** The reports a director can download. TRAVEL comes with Stage 9. */
public enum ReportType {
    INCOME("Income"),
    EXPENSES("Expenses"),
    WAGES("Wages"),
    COMMERCIAL("Commercial"),
    BUDGET("Budget"),
    TRAVEL("Travel");

    private final String label;

    ReportType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
