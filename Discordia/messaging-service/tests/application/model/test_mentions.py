from app.application.model.mentions import (
    MAX_MENTION_TOKENS,
    MentionToken,
    parse_mentions,
)
from tests.support import mention_directory


def _directory(**overrides):
    members = overrides.pop(
        "members",
        {
            "lucia": (),
            "mateo": ("Moderador",),
            "nico": ("Moderador", "Staff Senior"),
            "ana": (),
        },
    )
    overrides.setdefault("roles", ("Moderador", "Staff Senior"))
    return mention_directory(members=members, **overrides)


def test_resolves_a_username_case_insensitively() -> None:
    plan = parse_mentions("hola @Mateo", _directory(), author_username="lucia")

    assert plan.tokens == (MentionToken(kind="user", target="mateo"),)
    assert plan.recipients == ("mateo",)


def test_ignores_a_username_with_trailing_punctuation() -> None:
    plan = parse_mentions("hola @mateo, ¿cómo estás?", _directory(), author_username="lucia")

    assert plan.tokens == (MentionToken(kind="user", target="mateo"),)


def test_does_not_match_a_mention_inside_an_email_or_word() -> None:
    plan = parse_mentions("escribí a foo@mateo o @mateoX", _directory(), author_username="lucia")

    assert plan.tokens == ()


def test_resolves_a_role_with_spaces_by_longest_match() -> None:
    plan = parse_mentions(
        "aviso a @Staff Senior y @Moderador",
        _directory(),
        author_username="lucia",
    )

    assert plan.tokens == (
        MentionToken(kind="role", target="Staff Senior"),
        MentionToken(kind="role", target="Moderador"),
    )
    assert plan.recipients == ("nico", "mateo")


def test_a_username_wins_over_a_role_with_the_same_name() -> None:
    directory = mention_directory(
        members={"lucia": (), "moderador": ()},
        roles=("Moderador",),
    )

    plan = parse_mentions("hola @Moderador", directory, author_username="lucia")

    assert plan.tokens == (MentionToken(kind="user", target="moderador"),)
    assert plan.recipients == ("moderador",)


def test_everyone_without_permission_stays_plain_text() -> None:
    plan = parse_mentions(
        "@everyone miren", _directory(can_mention_everyone=False), author_username="lucia"
    )

    assert plan.tokens == ()
    assert plan.recipients == ()


def test_everyone_with_permission_reaches_every_member_except_the_author() -> None:
    plan = parse_mentions(
        "@everyone miren", _directory(can_mention_everyone=True), author_username="lucia"
    )

    assert plan.tokens == (MentionToken(kind="everyone", target="everyone"),)
    assert plan.recipients == ("mateo", "nico", "ana")


def test_deduplicates_tokens_and_recipients() -> None:
    plan = parse_mentions(
        "@mateo @mateo @Moderador",
        _directory(),
        author_username="lucia",
    )

    assert plan.tokens == (
        MentionToken(kind="user", target="mateo"),
        MentionToken(kind="role", target="Moderador"),
    )
    assert plan.recipients == ("mateo", "nico")


def test_self_mention_is_highlighted_but_not_notified() -> None:
    plan = parse_mentions("hola @lucia", _directory(), author_username="lucia")

    assert plan.tokens == (MentionToken(kind="user", target="lucia"),)
    assert plan.recipients == ()


def test_ignores_unknown_usernames() -> None:
    plan = parse_mentions("@desconocido hola", _directory(), author_username="lucia")

    assert plan.tokens == ()


def test_caps_the_number_of_tokens() -> None:
    members = {f"user{i}": () for i in range(MAX_MENTION_TOKENS + 5)}
    directory = mention_directory(members=members)
    content = " ".join(f"@user{i}" for i in range(MAX_MENTION_TOKENS + 5))

    plan = parse_mentions(content, directory, author_username="lucia")

    assert len(plan.tokens) == MAX_MENTION_TOKENS
