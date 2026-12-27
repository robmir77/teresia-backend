# Teresia Backend

Backend REST Quarkus per Teresia.

## Requisiti

- Java 21
- Maven 3.9+
- Quarkus 3.40 LTS

## Avvio

```bash
mvn quarkus:dev
```

Health: `GET /q/health`

## API preliminari

- `GET /api/v1/offers/map`
- `GET /api/v1/stores/nearby`

Le route sono inizialmente fail-closed: rispondono con `503` finché non vengono configurati fonti live autorizzate e il catalogo punti vendita. Non vengono restituiti prezzi dimostrativi o inventati.

## Regola dati

Le offerte e i prezzi promozionali sono risultati transitori. Non aggiungere persistenza, cache persistente o logging dei payload commerciali.
