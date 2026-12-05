.PHONY: logs test lint fmt build clean up down run

logs: 
	docker compose logs -f

run:
	./mvnw spring-boot:run

test:
	./mvnw test

lint:
	./mvnw spotless:check

fmt:
	./mvnw spotless:apply

build:
	./mvnw clean package

clean:
	docker compose down -v --rmi local --remove-orphans

up:
	docker compose up --build -d

down:
	docker compose down -v
