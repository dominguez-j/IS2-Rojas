.DEFAULT_GOAL := help

# Cargar .env si existe
ifneq (,$(wildcard ./.env))
    include .env
    export
endif

check-var = $(if $(strip $($1)),,$(error La variable $1 no está definida en el entorno ni en .env))

.PHONY: help check-env network db-run build app-run up down test logs clean format lint

help: ## Muestra la lista de comandos disponibles
	@grep -h -E '^[a-zA-Z_-]+:.*?## .*$$' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "\033[36m%-15s\033[0m %s\n", $$1, $$2}'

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

network: check-env ## Crea la red de Docker
	docker network inspect $(NETWORK_NAME) >/dev/null 2>&1 || docker network create $(NETWORK_NAME)

db-run: network ## Levanta el contenedor de la base de datos
	@docker rm -f $(DB_CONTAINER) >/dev/null 2>&1 || true
	docker run -d --name $(DB_CONTAINER) --network $(NETWORK_NAME) -p $(DATABASE_PORT):5432 \
	   -e POSTGRES_DB=$(DATABASE_NAME) \
	   -e POSTGRES_USER=$(DATABASE_USER) \
	   -e POSTGRES_PASSWORD=$(DATABASE_PASSWORD) \
	   $(DB_IMAGE)

build: check-env ## Construye la imagen Docker del backend
	docker build -t $(IMAGE_NAME) .

app-run: build network ## Corre el contenedor del backend
	@docker rm -f $(IMAGE_NAME) >/dev/null 2>&1 || true
	docker run -d --name $(IMAGE_NAME) --network $(NETWORK_NAME) -p $(PORT):$(PORT) \
	   -e HOST=$(HOST) \
	   -e PORT=$(PORT) \
	   -e ENVIRONMENT=$(ENVIRONMENT) \
	   -e DATABASE_HOST=$(DATABASE_HOST) \
	   -e DATABASE_PORT=5432 \
	   -e DATABASE_NAME=$(DATABASE_NAME) \
	   -e DATABASE_USER=$(DATABASE_USER) \
	   -e DATABASE_PASSWORD=$(DATABASE_PASSWORD) \
	   $(IMAGE_NAME)

up: ## Levanta todo el entorno con Docker Compose
	docker compose up --build -d

down: ## Detiene y elimina los contenedores creados por Compose
	docker compose down

logs: ## Muestra los logs
	docker compose logs -f

test: ## Ejecuta los tests unitarios y de integracion
	./mvnw test

clean: check-env ## Detiene y remueve contenedores y redes
	@docker rm -f $(IMAGE_NAME) $(DB_CONTAINER) >/dev/null 2>&1 || true
	@docker network rm $(NETWORK_NAME) >/dev/null 2>&1 || true

format: ## Aplica el formateador de codigo
	./mvnw spotless:apply

lint: ## Verifica el formato del codigo
	./mvnw spotless:check