# Teresia Backend

Backend REST Quarkus per Teresia.

## Requisiti

- Java 21
- Maven 3.9+
- PostgreSQL 16+ con estensione PostGIS 3.x

## Configurazione database

Impostare:

- `DB_USERNAME`
- `DB_PASSWORD`
- `DATABASE_JDBC_URL` (formato JDBC PostgreSQL, ad esempio `jdbc:postgresql://localhost:5432/teresia`)

In profilo dev sono disponibili i default locali `teresia/teresia` su `localhost:5432/teresia`. In altri profili le credenziali devono essere fornite dall'ambiente. Flyway applica automaticamente le migrazioni in `src/main/resources/db/migration`.

## Avvio

```bash
mvn quarkus:dev
```

Health: `GET /q/health`

## API

- `GET /api/v1/stores/nearby?lat=&lon=&radiusKm=&retailer=&limit=`
- `GET /api/v1/stores/{storeId}`
- `GET /api/v1/offers/map` (ricerca offerte live; resta fail-closed finché non esistono fonti autorizzate)

La ricerca dei negozi usa PostGIS e restituisce solo record attivi associati a fonti di catalogo abilitate e approvate. Finché non viene caricato un catalogo verificato, la risposta contiene un array `items` vuoto: non vengono creati negozi o coordinate dimostrative.

## Regola dati e diritti

Le offerte e i prezzi promozionali sono risultati transitori: non aggiungere persistenza, cache persistente o logging dei payload commerciali. Il catalogo dei negozi può essere persistito solo con provenienza verificabile. Nessuno scraping o import retail senza autorizzazione documentata. URL di immagini/loghi restituiti solo con diritti verificati.
