.DEFAULT_GOAL := help

ifneq (,$(wildcard ./.env))
    include .env
    export
endif

check-var = $(if $(strip$($1)),,$(error La variable $1 no esta definida en el entorno ni en .env))  .PHONY: help check-env network db-run build app-run up down test logs clean format lint  help: 	@grep -h -E '^[a-zA-Z_-]+:.*?## .*$$'$(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "\\033[36m%-15s\\033[0m %s\\n", $$1,$$2}'

check-env:
	@$(call check-var,IMAGE_NAME)
	@$(call check-var,NETWORK_NAME)
	@$(call check-var,DB_CONTAINER)
	@$(call check-var,DB_IMAGE)
	@$(call check-var,HOST)
	@$(call check-var,PORT)
	@$(call check-var,ENVIRONMENT)
	@$(call check-var,DATABASE_HOST)
	@$(call check-var,DATABASE_PORT)
	@$(call check-var,DATABASE_NAME)
	@$(call check-var,DATABASE_USER)
	@$(call check-var,DATABASE_PASSWORD)
	@true

network: check-env
	docker network inspect $(NETWORK_NAME) >/dev/null 2>&1 \vert{}\vert{} docker network create$(NETWORK_NAME)

db-run: network
	@docker rm -f $(DB_CONTAINER) >/dev/null 2>&1 || true
	docker run -d --name $(DB_CONTAINER) --network$(NETWORK_NAME) -p $(DATABASE_PORT):5432 \\ 	   -e POSTGRES_DB=$(DATABASE_NAME) \\
	   -e POSTGRES_USER=$(DATABASE_USER) \\
	   -e POSTGRES_PASSWORD=$(DATABASE_PASSWORD) \\$(DB_IMAGE)

build: check-env
	docker build -t $(IMAGE_NAME) .

app-run: build network
	@docker rm -f $(IMAGE_NAME) >/dev/null 2>&1 || true
	docker run -d --name $(IMAGE_NAME) --network$(NETWORK_NAME) -p $(PORT):$(PORT) \\
	   -e HOST=$(HOST) \\
	   -e PORT=$(PORT) \\
	   -e ENVIRONMENT=$(ENVIRONMENT) \\
	   -e DATABASE_HOST=$(DATABASE_HOST) \\
	   -e DATABASE_PORT=5432 \\
	   -e DATABASE_NAME=$(DATABASE_NAME) \\
	   -e DATABASE_USER=$(DATABASE_USER) \\
	   -e DATABASE_PASSWORD=$(DATABASE_PASSWORD) \\$(IMAGE_NAME)

up:
	docker compose up --build -d

down:
	docker compose down

logs:
	docker compose logs -f

test:
	go test ./...

clean: check-env
	@docker rm -f $(IMAGE_NAME)$(DB_CONTAINER) >/dev/null 2>&1 || true
	@docker network rm $(NETWORK_NAME) >/dev/null 2>&1 || true
	go clean

format:
	go fmt ./...

lint:
	golangci-lint run