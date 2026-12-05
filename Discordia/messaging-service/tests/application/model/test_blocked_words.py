import pytest

from app.application.model.blocked_words import contains_blocked_word


def test_matches_a_blocked_word_case_insensitively() -> None:
    assert contains_blocked_word("esto es un Insulto", frozenset({"insulto"}))


def test_matches_a_blocked_word_ignoring_punctuation_around_it() -> None:
    assert contains_blocked_word("¡Culo!", frozenset({"culo"}))


@pytest.mark.parametrize(
    "content",
    ["h0la", "hol4", "h0l4", "h0l@", "h01a", "H0L4", "¡H0L4!"],
)
def test_matches_leet_variants_of_a_blocked_word(content: str) -> None:
    assert contains_blocked_word(content, frozenset({"hola"}))


def test_matches_leet_variants_with_symbols_for_other_letters() -> None:
    assert contains_blocked_word("$4p0", frozenset({"sapo"}))
    assert contains_blocked_word("m!3rda", frozenset({"mierda"}))


@pytest.mark.parametrize("content", ["h0l4ndés", "1h0l4", "h0l4x", "h0l4_"])
def test_does_not_match_a_leet_variant_inside_another_word(content: str) -> None:
    assert not contains_blocked_word(content, frozenset({"hola"}))


def test_does_not_match_a_number_that_only_looks_like_a_leet_word() -> None:
    # "14" encaja con las variantes de "la", pero es un número, no una palabra.
    assert not contains_blocked_word("el año 14", frozenset({"la"}))
    assert not contains_blocked_word("5014", frozenset({"sola"}))


def test_matches_a_blocked_word_ignoring_vowel_accents() -> None:
    assert contains_blocked_word("esto es un imbécil", frozenset({"imbecil"}))
    assert contains_blocked_word("esto es un imbecil", frozenset({"imbécil"}))
    assert contains_blocked_word("IMBÉCIL", frozenset({"imbecil"}))


def test_does_not_fold_the_spanish_enye() -> None:
    assert contains_blocked_word("el año pasado", frozenset({"año"}))
    assert not contains_blocked_word("el año pasado", frozenset({"ano"}))


def test_does_not_match_a_blocked_word_inside_another_word() -> None:
    assert not contains_blocked_word("esto es un vínculo", frozenset({"culo"}))


def test_does_not_match_when_no_blocked_word_is_present() -> None:
    assert not contains_blocked_word("hola a todos", frozenset({"insulto", "spam"}))


def test_returns_false_for_an_empty_word_list() -> None:
    assert not contains_blocked_word("cualquier texto", frozenset())


def test_treats_blocked_words_as_regex_literals() -> None:
    assert not contains_blocked_word("hola", frozenset({"h.la"}))
    assert contains_blocked_word("h.la", frozenset({"h.la"}))
