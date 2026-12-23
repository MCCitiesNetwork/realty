package io.github.md5sha256.realty.party;

/**
 * The placeholders a party name's refusal can carry besides {@code <name>}, by their names in
 * {@code messages.yml}. Each refusal carries only those its message uses.
 */
public final class PartyPlaceholders {

    /** The type the refusal is about, as {@link PartyType#typeName()} gives it. */
    public static final String TYPE = "type";

    /** The prefixes a sender may use, as {@link PartyType#prefixes} gives them. */
    public static final String TYPES = "types";

    /** The prefixed forms of an ambiguous name, to choose from. */
    public static final String CHOICES = "choices";

    /** A firm's name. */
    public static final String FIRM = "firm";

    /** A role in a firm. */
    public static final String ROLE = "role";

    /** The form to write instead. */
    public static final String EXAMPLE = "example";

    private PartyPlaceholders() {}
}
