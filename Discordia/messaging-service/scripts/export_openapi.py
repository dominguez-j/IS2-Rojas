"""Regenera docs/openapi/openapi.json desde la aplicación FastAPI."""

import json
from pathlib import Path

from app.main import app

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "docs" / "openapi" / "openapi.json"


def main() -> None:
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_text(
        json.dumps(app.openapi(), indent=2, ensure_ascii=False, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(f"OpenAPI exportado en {OUTPUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
