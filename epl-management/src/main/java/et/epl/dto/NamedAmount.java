package et.epl.dto;

import java.math.BigDecimal;

/** A label with a money amount, e.g. one bar of "income by source". */
public record NamedAmount(String label, BigDecimal amount) {
}
