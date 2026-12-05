# Comandos ejecutar QA

## 1. Levantar de cero
```
USERS=500 bash qa.sh reset
```

### 1.1 Monitor
``` bash 
 $ qa.sh monitoreo
```
Se levanta grafana en: http://localhost:3000

## 2. Ejecutar pruebas
Tres corridas, esperando entre una y otra
```bash 
NIVELES=50,100,500 FASE=30 bash qa.sh mensajes 1
sleep 30
NIVELES=50,100,500 FASE=30 bash qa.sh mensajes 2
sleep 30
NIVELES=50,100,500 FASE=30 bash qa.sh mensajes 3
```
## 3.Comparar Resultados
``` bash 
 $ qa.sh comparar
```

## 4.Bajar y borrar bases
``` bash 
 $ qa.sh down -v
```
