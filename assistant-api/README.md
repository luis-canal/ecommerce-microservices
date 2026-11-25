# assistant-api — Assistente de busca com IA

Microsserviço que transforma uma frase do cliente em uma lista de produtos do catálogo, usando o Gemini (Google AI Studio). Porta `8900`, sem banco de dados e sem estado persistente.

> Contrato para o frontend: [API.md → Assistente de busca](../API.md#assistente-de-busca). Este arquivo resume o contrato e explica o funcionamento, a configuração e os testes.

## Contrato

```http
POST /ws/assistant/search
Authorization: Bearer <token de cliente>
Content-Type: application/json

{"message": "quero uma erva mate pura folha"}
```

Resposta `200 OK` (sempre que a mensagem é válida, mesmo com o Gemini fora do ar):

```json
{
  "reply": "Bah, tchê! Separei uma erva pura folha das boas pro teu chimarrão.",
  "products": [ { "id": 1, "name": "Erva-mate pura folha 1 kg", "...": "mesmo formato de GET /products" } ],
  "degraded": false
}
```

- `products`: até 8 itens no mesmo formato dos itens de `content` em `GET /products` (preços em BRL). Pode ser `[]`.
- `degraded: true`: o Gemini não respondeu (ou o catálogo estava fora do ar) e os produtos vieram da busca simples por palavras. A `reply` começa com `Bah, tô recuperando o fôlego, volta já, tchê!`.

| Status | Quando | Corpo (texto simples) |
|---|---|---|
| `200` | Busca concluída, normal ou degradada. | JSON acima |
| `400` | `message` ausente/vazia. | `A mensagem de busca é obrigatória.` |
| `400` | `message` com mais de 300 caracteres. | `A mensagem de busca deve ter no máximo 300 caracteres.` |
| `401` | Sem token ou token inválido/revogado (Gateway). | `Token ausente, inválido ou revogado.` |
| `403` | Token de administrador. | `Somente clientes podem usar o assistente de busca.` |
| `429` | Mais de 10 buscas por minuto pelo mesmo usuário; veja `Retry-After`. | `Bah, muitas buscas em pouco tempo, tchê! Espera um minutinho e tenta de novo.` |

## Como funciona

```text
POST /ws/assistant/search
  -> Gateway valida o JWT, injeta X-User-* e X-Gateway-Token
  -> assistant-api valida a mensagem e o limite por usuário
  -> catálogo ativo (cache de 60 s; GET /products do product-api, todas as páginas, via Consul)
  -> Gemini: catálogo compacto + mensagem -> {"productIds": [...], "reply": "..."} (schema JSON)
  -> IDs validados contra o catálogo -> produtos reais
```

1. **Catálogo.** O serviço lê `GET /products?targetCurrency=BRL` do `product-api` (`lb://product-api`, descoberto pelo Consul), percorrendo todas as páginas, e guarda o resultado em memória por 60 s (`assistant.catalog.ttl`). Se o `product-api` falhar, usa a última cópia; sem cópia, devolve `products: []` com `degraded: true`. Depois de uma falha, espera 10 s antes de tentar de novo.
2. **Gemini.** Chama `POST https://generativelanguage.googleapis.com/v1beta/models/{modelo}:generateContent` com:
   - `systemInstruction` com as regras do assistente;
   - um catálogo compacto (`id`, `nome`, `categoria`, `subcategoria`, `descricao` com até 160 caracteres; no máximo 300 produtos);
   - a mensagem serializada como string JSON e marcada como dado;
   - `generationConfig.responseMimeType = "application/json"` e `responseJsonSchema` com `productIds` (array de inteiros, até 8) e `reply` (string);
   - `thinkingConfig.thinkingLevel = "MINIMAL"`, para resposta rápida.
3. **Validação.** O serviço só aceita a saída no schema e descarta IDs que não existem no catálogo e IDs repetidos. Se o modelo indicar somente IDs inexistentes, `products` vem vazio com uma resposta padrão. Os produtos devolvidos são os objetos do catálogo: o modelo nunca gera nome, preço ou imagem.
4. **Modo degradado.** Com HTTP `429` ou `5xx`, timeout (8 s), resposta inválida ou bloqueada, ou sem chave, a busca usa palavras da mensagem (sem acentos, sem palavras comuns como "quero" e "uma") contra nome (peso 3), categoria/subcategoria (peso 2) e descrição (peso 1).

### Segurança

- **Chave.** O serviço lê `assistant.gemini.api-key` somente do Consul. A chave vai no cabeçalho `x-goog-api-key`, nunca na URL, e não aparece em logs nem em traces.
- **Logs.** Os logs registram o tamanho da mensagem, a quantidade de produtos, `degraded` e o motivo da falha (`RATE_LIMITED`, `TIMEOUT`, `MISSING_API_KEY`...). Eles nunca registram o texto do usuário.
- **Prompt injection.** A mensagem vai ao modelo como string JSON, separada do catálogo, e as regras de sistema mandam tratá-la apenas como texto de busca. Mesmo se o modelo desobedecer, a saída passa pelo schema e pela validação dos IDs: ele não consegue devolver produtos fora do catálogo nem dados inventados. A `reply` tem no máximo 300 caracteres.
- **Acesso.** Somente o Gateway chama o serviço (`X-Gateway-Token`); chamadas diretas recebem `401`.
- **Limite.** O limite é de 10 buscas por 60 s por usuário (`X-User-Id`), em memória. Ele zera quando o serviço reinicia e vale por instância.

## Configuração

O `docker/consul/config/load-config.sh` cadastra as propriedades em `config/assistant-api/`:

| Propriedade | Padrão | Origem |
|---|---|---|
| `server.port` | `8900` | load-config.sh |
| `assistant.gemini.api-key` | (vazio, modo degradado) | `GEMINI_API_KEY` em `docker/.env` |
| `assistant.gemini.model` | `gemini-3.5-flash-lite` | load-config.sh |
| `assistant.security.gateway-token` | gerado | segredo persistido no volume `auth_internal_secret` |
| `assistant.clients.product-api.base-url` | `http://product-api` | load-config.sh |

Outras propriedades, com padrão em `application.properties`: `assistant.gemini.timeout` (`8s`), `assistant.gemini.thinking-level` (`MINIMAL`; vazio para não enviar `thinkingConfig`), `assistant.gemini.max-catalog-items` (`300`), `assistant.catalog.ttl` (`60s`), `assistant.rate-limit.requests` (`10`) e `assistant.rate-limit.window` (`60s`).

O modelo `gemini-3.5-flash-lite` é o Flash-Lite estável indicado pela documentação para tarefas rápidas e baratas. Para trocar de modelo, altere `assistant.gemini.model` no Consul e reinicie o serviço. Se trocar para um modelo que não aceita `thinkingLevel: MINIMAL` (por exemplo, `gemini-3.8-flash`), ajuste também `assistant.gemini.thinking-level` para `LOW`; caso contrário, o Gemini responde `400` e toda busca fica degradada.

## Como subir

1. Crie uma chave em [aistudio.google.com/apikey](https://aistudio.google.com/apikey).
2. Em `docker/.env`, defina `GEMINI_API_KEY=<sua chave>` (modelo em `docker/.env.example`). Nunca versione a chave.
3. Suba os serviços a partir da raiz do repositório:

   ```bash
   docker compose --parallel 1 -f docker/docker-compose.yml up --build -d
   ```

   Se o ambiente já estava no ar, recarregue o Consul e suba o serviço novo:

   ```bash
   docker compose -f docker/docker-compose.yml up -d --build --force-recreate consul-config assistant-api gateway-api
   ```

4. Confira o carregamento: `docker logs consul-config` deve mostrar `Credencial cadastrada: config/assistant-api/assistant.gemini.api-key`, e o serviço `assistant-api` deve aparecer em <http://localhost:8500/ui>.

## Como testar

### Testes automatizados

```bash
cd assistant-api
./mvnw test        # Windows: mvnw.cmd test
```

Os testes não chamam o Gemini real. `GeminiClientTest` simula o Gemini com um servidor HTTP local. Os cenários cobertos são:

| Cenário | Teste |
|---|---|
| Sucesso (IDs + frase, partes de "thought" ignoradas, chave no cabeçalho) | `GeminiClientTest`, `AssistantServiceTest`, `AssistantControllerTest` |
| ID inválido descartado / só IDs inválidos | `AssistantServiceTest` |
| `429`, `503`, timeout, chave ausente, resposta fora do schema, resposta truncada, bloqueio | `GeminiClientTest` e `AssistantServiceTest` (degraded) |
| Mensagem vazia, longa (301) e no limite (300) | `AssistantControllerTest` |
| Limite de 10 por minuto e `Retry-After` | `AssistantControllerTest`, `UserRateLimiterTest` |
| `product-api` fora do ar (com e sem cache), paginação nos dois formatos de página | `CatalogCacheTest`, `ProductCatalogClientTest`, `AssistantServiceTest` |
| Contexto Spring completo, `401` sem credencial do Gateway, modo degradado sem chave | `AssistantApiApplicationTest` |
| Mensagem tratada como dado (string JSON) | `GeminiClientTest` |

### Teste manual com cURL

Use uma conta de cliente. O seed de demonstração cria, por exemplo, `ana.bertoldi@demo.example.com` com a senha `Demo@2026`.

```bash
# Token de cliente (no Linux/macOS use python3)
TOKEN=$(curl -s -X POST http://localhost:8080/auth/signin \
  -H "Content-Type: application/json" \
  -d '{"email":"ana.bertoldi@demo.example.com","password":"Demo@2026"}' \
  | python -c "import sys, json; print(json.load(sys.stdin)['token'])")

# Busca normal
curl -s -X POST http://localhost:8080/ws/assistant/search \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"message":"quero uma erva mate pura folha"}'

# 401 sem token
curl -i -X POST http://localhost:8080/ws/assistant/search \
  -H "Content-Type: application/json" -d '{"message":"cuia"}'

# 400 mensagem vazia
curl -i -X POST http://localhost:8080/ws/assistant/search \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"message":"  "}'

# 429: a 11ª busca no mesmo minuto
for i in $(seq 1 11); do
  curl -s -o /dev/null -w "%{http_code}\n" -X POST http://localhost:8080/ws/assistant/search \
    -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"message":"cuia"}'
done
```

Para ver o modo degradado, deixe `GEMINI_API_KEY` vazio em `docker/.env` e recrie `consul-config` e `assistant-api`. A resposta tem `"degraded": true`, e `docker logs assistant-api` mostra `Gemini indisponível (MISSING_API_KEY)`.

### Exemplo de resposta degradada

```json
{
  "reply": "Bah, tô recuperando o fôlego, volta já, tchê! Enquanto isso, separei o que achei pelo nome.",
  "products": [ { "id": 1, "name": "Erva-mate pura folha 1 kg", "...": "mesmo formato de GET /products" } ],
  "degraded": true
}
```
