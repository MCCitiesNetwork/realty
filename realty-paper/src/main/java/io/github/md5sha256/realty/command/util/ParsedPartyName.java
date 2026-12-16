package io.github.md5sha256.realty.command.util;

/**
 * What {@link PartyName#parse} gives: a {@link PartyName}, or a {@link PartyRefusal} saying why the
 * text is not one.
 */
public sealed interface ParsedPartyName permits PartyName, PartyRefusal {
}
