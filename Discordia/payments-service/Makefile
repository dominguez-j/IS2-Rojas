.PHONY: sync lock run test lint fmt pre-commit docker-build clean-pycache openapi

sync:
	uv sync --locked

lock:
	uv lock

run:
	uv run uvicorn app.main:app --reload --app-dir src --host 0.0.0.0 --port 8080

test:
	uv run pytest --cov=app --cov-report=term-missing

lint:
	uv run ruff check .
	uv run ruff format --check .

fmt:
	uv run ruff check --fix .
	uv run ruff format .

pre-commit:
	uv run pre-commit run --all-files

openapi:
	PYTHONPATH=src uv run python scripts/export_openapi.py

docker-build:
	docker build --pull -t payments-service:local .

clean-pycache:
	find . \( -path ./.git -o -path ./.venv \) -prune -o -type d -name __pycache__ -prune -exec rm -r -- {} +
