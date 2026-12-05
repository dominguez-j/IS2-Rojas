.PHONY: sync lock run test test-qa lint fmt pre-commit docker-build clean-pycache

sync:
	uv sync --locked

lock:
	uv lock

run:
	uv run uvicorn app.main:asgi_app --reload --app-dir src --host 0.0.0.0 --port 8080 --no-access-log

test:
	uv run pytest --cov=app --cov-report=term-missing

test-qa:
	uv run --locked pytest --qa-compose tests/qa -q -s

lint:
	uv run ruff check .
	uv run ruff format --check .

fmt:
	uv run ruff check --fix .
	uv run ruff format .

pre-commit:
	uv run pre-commit run --all-files

docker-build:
	docker build --pull -t notifications-service:local .

clean-pycache:
	find . \( -path ./.git -o -path ./.venv \) -prune -o -type d -name __pycache__ -prune -exec rm -r -- {} +
