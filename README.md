# spring-payment-api-lab

Payment API mínima com ledger append-only, construída sobre o mesmo
contrato do `spring-app-ping-lab` (Java 21, `/ping` → `pong`,
`/whoami` → `pong from <pod>`, UID 65532, Actuator/Micrometer).

> **Repos irmãos (extraídos em 2026-12-13):**
> - **Schema/DML + infra de dados:** [`ddl-dml-payment-api-lab`](../ddl-dml-payment-api-lab)
>   — DDL `ledger_entries`, exemplos DML e manifestos MariaDB/Redis.
>   Este repo **não** tem Flyway nem `deploy/k8s/`: o schema é aplicado
>   externamente (ver README de lá) antes do deploy da app.
> - **Testes Karate (QA):** [`karate-payment-api-lab`](../karate-payment-api-lab)
>   — features contra a URL do pod em execução; este repo não tem mais
>   dependência Karate.

## Ledger

Uma tabela só (`ledger_entries`, DDL em `ddl-dml-payment-api-lab/db/migration/V1__ledger_entries.sql`):

| coluna            | tipo       | nota                                             |
| ----------------- | ---------- | ------------------------------------------------ |
| `id`              | BIGINT     | PK AUTO_INCREMENT                                |
| `user_hash`       | CHAR(64)   | SHA-256 hex do userId (servidor calcula; o id puro nunca é gravado) |
| `direction`       | VARCHAR(16)| `in` \| `out` (CHECK)                            |
| `amount_cents`    | BIGINT     | sempre > 0 (CHECK); o sinal vem da direção       |
| `idempotency_key` | CHAR(36)   | UNIQUE — replay devolve a linha original         |
| `created_at`      | TIMESTAMP(6)| DEFAULT CURRENT_TIMESTAMP(6)                    |

Saldo = `Σ(in) − Σ(out)` por usuário. A app só faz INSERT/SELECT.
Saldo pode ficar negativo (ledger é registro, não conta com regra de negócio).

## API

```sh
# lança crédito
curl -X POST http://localhost:8080/ledger/entries -H 'Content-Type: application/json' \
  -d '{"userId":"alice","direction":"in","amountCents":10000,"idempotencyKey":"'$(uuidgen)'"}'
# saldo (cache Redis 30s, invalidado a cada POST)
curl 'http://localhost:8080/ledger/balance?userId=alice'
# extrato recente
curl 'http://localhost:8080/ledger/entries?userId=alice&limit=50'
```

Repetir o mesmo `idempotencyKey` não duplica o lançamento (retorna a linha
original com o mesmo `id`).

## Infra (k3s, namespace `apps`)

- MariaDB 11 + Redis 7 são provisionados pelo repo
  **ddl-dml-payment-api-lab** (`k8s/mariadb.yaml`, `k8s/redis.yaml` lá) —
  *Postgres não roda no A50*: o kernel tem `# CONFIG_SYSVIPC is not set`.
  O MariaDB/InnoDB usa mmap anônimo e funciona. Probes generosos nos
  manifestos: init frio no A50 é lento e o timeout default de 1s do probe
  matava o container no meio do init.
- App: chart `spring-app` (repo charts) com `deploy/values.yaml`
  (NodePort 30082). Credenciais do banco vêm do Secret `payment-db`
  (chaves `DB_USER`, `DB_NAME`, `DB_PASSWORD`), criado fora do Git.
- Pré-requisito de deploy: schema aplicado (README do ddl-dml) — sem ele
  a app sobe, mas as rotas `/ledger/*` falham (não há mais Flyway aqui).
- Na tailnet, NodePort não é alcançável (restrição do aparelho): usar
  `ssh -p 8022 -fN -L 8082:127.0.0.1:30082 u0_a260@galaxy-a50` e
  `curl localhost:8082/...` (validado), ou um forwarder socat dedicado.

## Testes

```sh
mvn test -s maven-settings.xml
```

Todos os testes `@SpringBootTest` sobem MariaDB/Redis reais via
Testcontainers (`LedgerTestBase`, que aplica o DDL de teste via JDBC —
espelho do `V1` do ddl-dml). Com Docker muito novo
(≥29, API mínima 1.40), o docker-java antigo quebra com
`client version 1.32 is too old` — rode com `-DargLine="-Dapi.version=1.44"`.

Os testes Karate E2E moram no repo **karate-payment-api-lab** e rodam
contra o pod em execução (`mvn test -DbaseUrl=http://localhost:8082`
após abrir o túnel SSH acima) — para o time de QA.
