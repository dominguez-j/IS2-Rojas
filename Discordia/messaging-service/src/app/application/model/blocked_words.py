"""Detección de palabras prohibidas en el contenido de un mensaje."""

import re
from functools import lru_cache

# Variantes leet más habituales: una palabra prohibida también bloquea sus
# sustituciones por números o símbolos ("hola" bloquea "h0la", "hol4" y "h0l4").
# Cada letra se compara con una clase de caracteres, así que una misma variante
# puede representar letras distintas ("1" sirve para "i" y para "l").
_LEET_ALTERNATIVES: dict[str, str] = {
    "a": "a4@",
    "b": "b8",
    "e": "e3",
    "g": "g9",
    "i": "i1!|",
    "l": "l1|",
    "o": "o0",
    "s": "s5$",
    "t": "t7",
    "z": "z2",
}

# Las vocales acentuadas se comparan como su vocal base: "imbécil" y "imbecil"
# son la misma palabra. La "ñ" queda intacta para no confundir "año" con "ano".
_ACCENT_FOLD = str.maketrans(
    "áàäâãéèëêíìïîóòöôõúùüû",
    "aaaaaeeeeiiiiooooouuuu",
)


@lru_cache(maxsize=1024)
def _compile_pattern(word: str) -> re.Pattern[str]:
    """Compila una palabra con sus variantes leet y límites de palabra."""
    parts: list[str] = []
    for char in word.lower().translate(_ACCENT_FOLD):
        alternatives = _LEET_ALTERNATIVES.get(char)
        if alternatives is None:
            parts.append(re.escape(char))
        else:
            escaped = "".join(re.escape(alternative) for alternative in alternatives)
            parts.append(f"[{escaped}]")

    # `\b` no sirve cuando la variante termina en un símbolo como "@": el límite
    # solo existe entre palabra y no-palabra. Los lookarounds prohíben letras,
    # dígitos o guiones bajos alrededor, que es lo que define "palabra completa".
    return re.compile(rf"(?<!\w){''.join(parts)}(?!\w)")


def contains_blocked_word(content: str, blocked_words: frozenset[str]) -> bool:
    """True si alguna palabra prohibida aparece como palabra completa.

    No distingue mayúsculas ni acentos y también reconoce variantes leet: "hola"
    bloquea "h0la", "hol4" y "h0l4". Una coincidencia formada solo por números no
    cuenta, para no bloquear fechas o cantidades que casualmente encajan con la
    variante.
    """
    lowered = content.lower().translate(_ACCENT_FOLD)
    for word in blocked_words:
        match = _compile_pattern(word).search(lowered)
        if match is not None and any(char.isalpha() for char in match.group()):
            return True
    return False
