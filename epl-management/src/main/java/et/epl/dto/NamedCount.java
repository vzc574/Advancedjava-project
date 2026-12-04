package et.epl.dto;

/** A label with a count, e.g. "DEF: 8" or "LICENSED: 12". */
public record NamedCount(String label, long count) {
}
