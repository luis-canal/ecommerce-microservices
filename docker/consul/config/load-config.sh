#!/bin/sh

set -eu

echo "=========================================="
echo " Carregando configurações no Consul"
echo "=========================================="

# Aguarda o Consul responder à API HTTP.
until consul members >/dev/null 2>&1; do
    echo "Aguardando o Consul..."
    sleep 2
done

# Função auxiliar para cadastrar uma configuração.
put() {
    consul kv put "$1" "$2"
}

# Cadastra uma credencial externa recebida por variável de ambiente.
# O valor vai pela entrada padrão: não aparece na linha de comando nem no log,
# e um valor iniciado por "@" ou "-" não é interpretado pelo consul kv put.
# Variável vazia ou ausente remove a chave, para não deixar valor antigo no Consul.
put_external() {
    key="$1"
    # $2 é sempre um nome fixo deste script, nunca um valor externo.
    eval "value=\${$2:-}"
    value="$(printf '%s' "$value" | tr -d '\r')"
    if [ -n "$value" ]; then
        printf '%s' "$value" | consul kv put "$key" - >/dev/null
        echo "Credencial cadastrada: $key"
    else
        consul kv delete "$key" >/dev/null
        echo "Credencial ausente ($2): $key não cadastrada"
    fi
}

# ==========================================================
# CONFIGURAÇÕES GERAIS - TODAS AS APLICAÇÕES
# ==========================================================

put "config/application/management.endpoints.web.exposure.include" "*"
put "config/application/management.endpoint.health.show-components" "always"
put "config/application/management.endpoint.health.show-details" "always"
put "config/application/management.health.livenessstate.enabled" "true"
put "config/application/management.health.readinessstate.enabled" "true"
put "config/application/management.health.db.enabled" "true"

# Inclui a mensagem da ResponseStatusException no corpo do erro (ex.: motivo do 409 do carrinho).
# As mensagens são escritas para o usuário; stack trace e exceção continuam ocultos.
# No Spring Boot 4 a propriedade é spring.web.error.* (server.error.* não existe mais).
put "config/application/spring.web.error.include-message" "always"

# Registra cada serviço no Consul pelo IP, não pelo hostname do contêiner. Com hostname, o Gateway
# guarda em cache o IP antigo e responde 500 depois que um serviço reinicia com outro IP.
put "config/application/spring.cloud.consul.discovery.prefer-ip-address" "true"


# ==========================================================
# PRODUCT API
# ==========================================================

put "config/product-api/server.port" "8000"

# Banco de dados
put "config/product-api/spring.datasource.url" \
    "jdbc:postgresql://product-db:5432/db_product"
put "config/product-api/spring.datasource.username" "postgres"
put "config/product-api/spring.datasource.password" "postgres"

# Mensagem de promoção
put "config/product-api/app.promotion.message" \
    "Promoção Semana do Cliente"

# Mensagem em inglês
put "config/product-api,en/app.promotion.message" \
    "Christmas Promotion!!!!"

# Retry - Currency API
put "config/product-api/resilience4j.retry.instances.currency-api.max-attempts" "3"
put "config/product-api/resilience4j.retry.instances.currency-api.wait-duration" "1s"

# Circuit Breaker - Currency API
put "config/product-api/resilience4j.circuitbreaker.instances.currency-api.sliding-window-type" "COUNT_BASED"
put "config/product-api/resilience4j.circuitbreaker.instances.currency-api.sliding-window-size" "5"
put "config/product-api/resilience4j.circuitbreaker.instances.currency-api.minimum-number-of-calls" "5"
put "config/product-api/resilience4j.circuitbreaker.instances.currency-api.failure-rate-threshold" "50"
put "config/product-api/resilience4j.circuitbreaker.instances.currency-api.wait-duration-in-open-state" "100s"

# Exceção ignorada pelo Circuit Breaker
put "config/product-api/resilience4j.circuitbreaker.instances.currency-api.ignore-exceptions" "io.github.resilience4j.circuitbreaker.CallNotPermittedException"

# Integração com o Inventory API (disponibilidade no catálogo)
put "config/product-api/product.clients.inventory-api.base-url" "http://inventory-api"

# Retry - Inventory API (espera curta: o catálogo não deve ficar parado esperando o estoque)
put "config/product-api/resilience4j.retry.instances.inventory-api.max-attempts" "3"
put "config/product-api/resilience4j.retry.instances.inventory-api.wait-duration" "200ms"
put "config/product-api/resilience4j.retry.instances.inventory-api.ignore-exceptions" "io.github.resilience4j.circuitbreaker.CallNotPermittedException"

# Circuit Breaker - Inventory API
put "config/product-api/resilience4j.circuitbreaker.instances.inventory-api.sliding-window-type" "COUNT_BASED"
put "config/product-api/resilience4j.circuitbreaker.instances.inventory-api.sliding-window-size" "5"
put "config/product-api/resilience4j.circuitbreaker.instances.inventory-api.minimum-number-of-calls" "5"
put "config/product-api/resilience4j.circuitbreaker.instances.inventory-api.failure-rate-threshold" "50"
put "config/product-api/resilience4j.circuitbreaker.instances.inventory-api.wait-duration-in-open-state" "30s"
put "config/product-api/resilience4j.circuitbreaker.instances.inventory-api.ignore-exceptions" "io.github.resilience4j.circuitbreaker.CallNotPermittedException"

# Cache - Currency API
put "config/product-api/spring.cache.type" "caffeine"
put "config/product-api/spring.cache.cache-names" "currency-api"
put "config/product-api/spring.cache.caffeine.spec" "maximumSize=1000,expireAfterWrite=10m"

# Ordem dos aspectos
put "config/product-api/resilience4j.retry.retry-aspect-order" "100"
put "config/product-api/resilience4j.circuitbreaker.circuit-breaker-aspect-order" "101"

# Armazenamento de imagens (compatível com S3; ex.: Supabase Storage).
# Os valores vêm de docker/.env, lido somente por este carregador.
put_external "config/product-api/app.storage.s3.endpoint"   "STORAGE_S3_ENDPOINT"
put_external "config/product-api/app.storage.s3.region"     "STORAGE_S3_REGION"
put_external "config/product-api/app.storage.s3.access-key" "STORAGE_S3_ACCESS_KEY"
put_external "config/product-api/app.storage.s3.secret-key" "STORAGE_S3_SECRET_KEY"
put_external "config/product-api/app.storage.s3.bucket"     "STORAGE_S3_BUCKET"
put_external "config/product-api/app.storage.public-base-url" "STORAGE_PUBLIC_BASE_URL"


# ==========================================================
# CURRENCY API
# ==========================================================

put "config/currency-api/server.port" "8100"

# Banco de dados
put "config/currency-api/spring.datasource.url" \
    "jdbc:postgresql://currency-db:5432/db_currency"
put "config/currency-api/spring.datasource.username" "postgres"
put "config/currency-api/spring.datasource.password" "postgres"

# Retry - BCB
put "config/currency-api/resilience4j.retry.instances.bcb-currency.max-attempts" "3"
put "config/currency-api/resilience4j.retry.instances.bcb-currency.wait-duration" "1s"

put "config/currency-api/app.currency.bcb.quote-date" "2025-10-10"
put "config/currency-api/app.currency.bcb.connect-timeout" "2s"
put "config/currency-api/app.currency.bcb.read-timeout" "5s"

# Circuit Breaker - BCB
put "config/currency-api/resilience4j.circuitbreaker.instances.bcb-currency.sliding-window-type" "COUNT_BASED"
put "config/currency-api/resilience4j.circuitbreaker.instances.bcb-currency.sliding-window-size" "5"
put "config/currency-api/resilience4j.circuitbreaker.instances.bcb-currency.minimum-number-of-calls" "5"
put "config/currency-api/resilience4j.circuitbreaker.instances.bcb-currency.failure-rate-threshold" "50"
put "config/currency-api/resilience4j.circuitbreaker.instances.bcb-currency.wait-duration-in-open-state" "100s"

# Exceção ignorada pelo Circuit Breaker
put "config/currency-api/resilience4j.circuitbreaker.instances.bcb-currency.ignore-exceptions" "io.github.resilience4j.circuitbreaker.CallNotPermittedException"

# Cache - BCB
put "config/currency-api/spring.cache.type" "caffeine"
put "config/currency-api/spring.cache.cache-names" "bcb-currency"
put "config/currency-api/spring.cache.caffeine.spec" "maximumSize=1000,expireAfterWrite=10m"

# Ordem dos aspectos
put "config/currency-api/resilience4j.retry.retry-aspect-order" "100"
put "config/currency-api/resilience4j.circuitbreaker.circuit-breaker-aspect-order" "101"

put "config/currency-api/app.currency.bcb.base-url" "https://olinda.bcb.gov.br/olinda/servico/PTAX/versao/v1/odata"
put "config/currency-api/app.currency.bcb.quote-date" "2025-10-10"
put "config/currency-api/app.currency.bcb.connect-timeout" "2s"
put "config/currency-api/app.currency.bcb.read-timeout" "5s"



# ==========================================================
# AUTH API
# ==========================================================

SECRET_FILE="/run/secrets/auth_internal_secret"
if [ ! -s "$SECRET_FILE" ]; then
    umask 077
    generated_secret="$(consul keygen)"
    if [ "${#generated_secret}" -lt 32 ]; then
        echo "Não foi possível gerar um segredo interno válido" >&2
        exit 1
    fi
    printf '%s' "$generated_secret" > "$SECRET_FILE"
fi

AUTH_INTERNAL_SECRET="$(cat "$SECRET_FILE")"
if [ "${#AUTH_INTERNAL_SECRET}" -lt 32 ]; then
    echo "O segredo interno persistido é inválido" >&2
    exit 1
fi

SERVICE_AUTH_SECRET_FILE="/run/secrets/service_auth_token"
if [ ! -s "$SERVICE_AUTH_SECRET_FILE" ]; then
    umask 077
    generated_secret="$(consul keygen)"
    if [ "${#generated_secret}" -lt 32 ]; then
        echo "Não foi possível gerar uma credencial serviço-a-serviço válida" >&2
        exit 1
    fi
    printf '%s' "$generated_secret" > "$SERVICE_AUTH_SECRET_FILE"
fi

SERVICE_AUTH_TOKEN="$(cat "$SERVICE_AUTH_SECRET_FILE")"
if [ "${#SERVICE_AUTH_TOKEN}" -lt 32 ]; then
    echo "A credencial serviço-a-serviço persistida é inválida" >&2
    exit 1
fi

GATEWAY_DOWNSTREAM_SECRET_FILE="/run/secrets/gateway_downstream_token"
if [ ! -s "$GATEWAY_DOWNSTREAM_SECRET_FILE" ]; then
    umask 077
    generated_secret="$(consul keygen)"
    if [ "${#generated_secret}" -lt 32 ]; then
        echo "Não foi possível gerar uma credencial do Gateway válida" >&2
        exit 1
    fi
    printf '%s' "$generated_secret" > "$GATEWAY_DOWNSTREAM_SECRET_FILE"
fi

GATEWAY_DOWNSTREAM_TOKEN="$(cat "$GATEWAY_DOWNSTREAM_SECRET_FILE")"
if [ "${#GATEWAY_DOWNSTREAM_TOKEN}" -lt 32 ]; then
    echo "A credencial do Gateway persistida é inválida" >&2
    exit 1
fi

GATEWAY_ORDER_SECRET_FILE="/run/secrets/gateway_order_downstream_token"
if [ ! -s "$GATEWAY_ORDER_SECRET_FILE" ]; then
    umask 077
    generated_secret="$(consul keygen)"
    if [ "${#generated_secret}" -lt 32 ]; then
        echo "Não foi possível gerar uma credencial Gateway-Order válida" >&2
        exit 1
    fi
    printf '%s' "$generated_secret" > "$GATEWAY_ORDER_SECRET_FILE"
fi

GATEWAY_ORDER_TOKEN="$(cat "$GATEWAY_ORDER_SECRET_FILE")"
if [ "${#GATEWAY_ORDER_TOKEN}" -lt 32 ]; then
    echo "A credencial Gateway-Order persistida é inválida" >&2
    exit 1
fi

GATEWAY_CART_SECRET_FILE="/run/secrets/gateway_cart_downstream_token"
if [ ! -s "$GATEWAY_CART_SECRET_FILE" ]; then
    umask 077
    generated_secret="$(consul keygen)"
    if [ "${#generated_secret}" -lt 32 ]; then
        echo "Não foi possível gerar uma credencial Gateway-Cart válida" >&2
        exit 1
    fi
    printf '%s' "$generated_secret" > "$GATEWAY_CART_SECRET_FILE"
fi

GATEWAY_CART_TOKEN="$(cat "$GATEWAY_CART_SECRET_FILE")"
if [ "${#GATEWAY_CART_TOKEN}" -lt 32 ]; then
    echo "A credencial Gateway-Cart persistida é inválida" >&2
    exit 1
fi

GATEWAY_ANALYTICS_SECRET_FILE="/run/secrets/gateway_analytics_downstream_token"
if [ ! -s "$GATEWAY_ANALYTICS_SECRET_FILE" ]; then
    umask 077
    generated_secret="$(consul keygen)"
    if [ "${#generated_secret}" -lt 32 ]; then
        echo "Não foi possível gerar uma credencial Gateway-Analytics válida" >&2
        exit 1
    fi
    printf '%s' "$generated_secret" > "$GATEWAY_ANALYTICS_SECRET_FILE"
fi

GATEWAY_ANALYTICS_TOKEN="$(cat "$GATEWAY_ANALYTICS_SECRET_FILE")"
if [ "${#GATEWAY_ANALYTICS_TOKEN}" -lt 32 ]; then
    echo "A credencial Gateway-Analytics persistida é inválida" >&2
    exit 1
fi

GATEWAY_PAYMENT_SECRET_FILE="/run/secrets/gateway_payment_downstream_token"
if [ ! -s "$GATEWAY_PAYMENT_SECRET_FILE" ]; then
    umask 077
    generated_secret="$(consul keygen)"
    if [ "${#generated_secret}" -lt 32 ]; then
        echo "Não foi possível gerar uma credencial Gateway-Payment válida" >&2
        exit 1
    fi
    printf '%s' "$generated_secret" > "$GATEWAY_PAYMENT_SECRET_FILE"
fi

GATEWAY_PAYMENT_TOKEN="$(cat "$GATEWAY_PAYMENT_SECRET_FILE")"
if [ "${#GATEWAY_PAYMENT_TOKEN}" -lt 32 ]; then
    echo "A credencial Gateway-Payment persistida é inválida" >&2
    exit 1
fi

GATEWAY_ASSISTANT_SECRET_FILE="/run/secrets/gateway_assistant_downstream_token"
if [ ! -s "$GATEWAY_ASSISTANT_SECRET_FILE" ]; then
    umask 077
    generated_secret="$(consul keygen)"
    if [ "${#generated_secret}" -lt 32 ]; then
        echo "Não foi possível gerar uma credencial Gateway-Assistant válida" >&2
        exit 1
    fi
    printf '%s' "$generated_secret" > "$GATEWAY_ASSISTANT_SECRET_FILE"
fi

GATEWAY_ASSISTANT_TOKEN="$(cat "$GATEWAY_ASSISTANT_SECRET_FILE")"
if [ "${#GATEWAY_ASSISTANT_TOKEN}" -lt 32 ]; then
    echo "A credencial Gateway-Assistant persistida é inválida" >&2
    exit 1
fi

put "config/auth-api/server.port" "8200"
put "config/auth-api/app.auth.internal-secret" "$AUTH_INTERNAL_SECRET"

# O gateway utiliza o mesmo segredo ao consultar a validação interna do auth-api.
put "config/gateway-api/app.auth.internal-secret" "$AUTH_INTERNAL_SECRET"
put "config/gateway-api/app.auth.internal-url" "http://auth-api:8200"

# Banco de dados
put "config/auth-api/spring.datasource.url" "jdbc:postgresql://auth-db:5432/db_user"
put "config/auth-api/spring.datasource.username" "postgres"
put "config/auth-api/spring.datasource.password" "postgres"

# Credenciais compartilhadas para chamadas internas.
put "config/product-api/inventory.security.service-token" "$SERVICE_AUTH_TOKEN"
put "config/inventory-api/inventory.security.service-token" "$SERVICE_AUTH_TOKEN"
put "config/gateway-api/gateway.security.service-token" "$SERVICE_AUTH_TOKEN"

put "config/inventory-api/inventory.security.gateway-token" "$GATEWAY_DOWNSTREAM_TOKEN"
put "config/gateway-api/gateway.security.inventory-downstream-token" "$GATEWAY_DOWNSTREAM_TOKEN"
put "config/order-api/order.security.gateway-token" "$GATEWAY_ORDER_TOKEN"
put "config/gateway-api/gateway.security.order-downstream-token" "$GATEWAY_ORDER_TOKEN"
put "config/cart-api/cart.security.gateway-token" "$GATEWAY_CART_TOKEN"
put "config/gateway-api/gateway.security.cart-downstream-token" "$GATEWAY_CART_TOKEN"
put "config/analytics-api/analytics.security.gateway-token" "$GATEWAY_ANALYTICS_TOKEN"
put "config/gateway-api/gateway.security.analytics-downstream-token" "$GATEWAY_ANALYTICS_TOKEN"
put "config/payment-api/payment.security.gateway-token" "$GATEWAY_PAYMENT_TOKEN"
put "config/gateway-api/gateway.security.payment-downstream-token" "$GATEWAY_PAYMENT_TOKEN"
put "config/assistant-api/assistant.security.gateway-token" "$GATEWAY_ASSISTANT_TOKEN"
put "config/gateway-api/gateway.security.assistant-downstream-token" "$GATEWAY_ASSISTANT_TOKEN"


# ==========================================================
# INVENTORY API
# ==========================================================

put "config/inventory-api/server.port" "8400"

# Banco de dados
put "config/inventory-api/spring.datasource.url" \
    "jdbc:postgresql://inventory-db:5432/db_inventory"
put "config/inventory-api/spring.datasource.username" "postgres"
put "config/inventory-api/spring.datasource.password" "postgres"

# Integração com Product API e expiração das reservas.
put "config/inventory-api/inventory.clients.product-api.base-url" "http://product-api"
put "config/inventory-api/inventory.reservations.expiration-scan-ms" "30000"


# ==========================================================
# ORDER API
# ==========================================================

put "config/order-api/server.port" "8300"

# Banco de dados
put "config/order-api/spring.datasource.url" \
    "jdbc:postgresql://order-db:5432/db_order"
put "config/order-api/spring.datasource.username" "postgres"
put "config/order-api/spring.datasource.password" "postgres"
put "config/order-api/order.security.service-token" "$SERVICE_AUTH_TOKEN"
put "config/order-api/order.clients.inventory-api.service-token" "$SERVICE_AUTH_TOKEN"
put "config/order-api/order.clients.product-api.base-url" "http://product-api"
put "config/order-api/order.clients.currency-api.base-url" "http://currency-api"
put "config/order-api/order.clients.inventory-api.base-url" "http://inventory-api"
put "config/order-api/order.reservations.expiration-scan-ms" "30000"

# ==========================================================
# CART API
# ==========================================================

put "config/cart-api/server.port" "8600"
put "config/cart-api/spring.datasource.url" \
    "jdbc:postgresql://cart-db:5432/db_cart"
put "config/cart-api/spring.datasource.username" "postgres"
put "config/cart-api/spring.datasource.password" "postgres"
put "config/cart-api/cart.security.service-token" "$SERVICE_AUTH_TOKEN"
put "config/cart-api/cart.clients.product-api.base-url" "http://product-api"
put "config/cart-api/cart.clients.inventory-api.base-url" "http://inventory-api"

# ==========================================================
# ANALYTICS API
# ==========================================================

put "config/analytics-api/server.port" "8700"
put "config/analytics-api/spring.datasource.url"     "jdbc:postgresql://analytics-db:5432/analytics_db"
put "config/analytics-api/spring.datasource.username" "postgres"
put "config/analytics-api/spring.datasource.password" "postgres"
put "config/analytics-api/analytics.security.service-token" "$SERVICE_AUTH_TOKEN"
put "config/analytics-api/analytics.clients.order-api.base-url" "http://order-api"
put "config/analytics-api/analytics.clients.inventory-api.base-url" "http://inventory-api"
put "config/analytics-api/analytics.collection.interval-ms" "300000"

# ==========================================================
# PAYMENT API
# ==========================================================
put "config/payment-api/server.port" "8800"
put "config/payment-api/spring.datasource.url"     "jdbc:postgresql://payment-db:5432/payment_db"
put "config/payment-api/spring.datasource.username" "postgres"
put "config/payment-api/spring.datasource.password" "postgres"
put "config/payment-api/payment.security.service-token" "$SERVICE_AUTH_TOKEN"
put "config/payment-api/payment.clients.order-api.base-url" "http://order-api"
put "config/payment-api/payment.min-reservation-seconds" "120"

# Provedor: "simulated" (padrão, demonstração acadêmica, sem credenciais) ou "stripe".
payment_provider="$(printf '%s' "${PAYMENT_PROVIDER:-simulated}" | tr -d '\r')"
put "config/payment-api/payment.provider" "${payment_provider:-simulated}"

# Stripe (somente modo teste, usado apenas com PAYMENT_PROVIDER=stripe).
# Os valores vêm de docker/.env, lido somente por este carregador.
put_external "config/payment-api/payment.stripe.secret-key"     "STRIPE_SECRET_KEY"
put_external "config/payment-api/payment.stripe.webhook-secret" "STRIPE_WEBHOOK_SECRET"
put_external "config/payment-api/payment.stripe.success-url"    "PAYMENT_SUCCESS_URL"
put_external "config/payment-api/payment.stripe.cancel-url"     "PAYMENT_CANCEL_URL"
# Deep links do app (opcionais: sem valor, o payment-api usa oma://payment/success e oma://payment/cancel).
put_external "config/payment-api/payment.return.app-success-url" "PAYMENT_APP_SUCCESS_URL"
put_external "config/payment-api/payment.return.app-cancel-url"  "PAYMENT_APP_CANCEL_URL"

# ==========================================================
# ASSISTANT API (busca com IA - Gemini)
# ==========================================================
put "config/assistant-api/server.port" "8900"
put "config/assistant-api/assistant.clients.product-api.base-url" "http://product-api"
put "config/assistant-api/assistant.gemini.model" "gemini-3.5-flash-lite"

# Chave do Google AI Studio. O valor vem de docker/.env, lido somente por este carregador;
# o assistant-api lê a chave apenas do Consul. Sem chave, a busca responde em modo degradado.
put_external "config/assistant-api/assistant.gemini.api-key" "GEMINI_API_KEY"

# ==========================================================
# OBSERVABILIDADE - MÉTRICAS E TRACING
# ==========================================================

# Identificação das aplicações
put "config/application/management.prometheus.metrics.export.enabled" "true"

# Tracing
put "config/application/management.tracing.enabled" "true"
put "config/application/management.tracing.sampling.probability" "1.0"

# Exportação dos traces para Zipkin
put "config/application/management.tracing.export.zipkin.endpoint" "http://zipkin:9411/api/v2/spans"

# ==========================================================
# FINALIZAÇÃO
# ==========================================================

echo "=========================================="
echo " Configurações carregadas com sucesso!"
echo "=========================================="