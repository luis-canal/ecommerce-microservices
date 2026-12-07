# Como remover o assistant-api

Guia para desligar ou remover o assistente de busca com IA (`assistant-api`) sem afetar os outros serviços. Nenhum outro microsserviço depende dele: o catálogo, o carrinho, os pedidos e os pagamentos continuam iguais.

## Opção 1: desligar sem mudar código

Use esta opção para parar o assistente por um tempo.

1. Pare o container:

   ```bash
   docker compose -f docker/docker-compose.yml stop assistant-api
   ```

2. O Gateway responde `503` em `/ws/assistant/**`. As outras rotas continuam normais.
3. Para religar, rode `docker compose -f docker/docker-compose.yml start assistant-api`.

Para desligar só a IA e manter a busca por palavras, deixe `GEMINI_API_KEY` vazia em `docker/.env` e recrie `consul-config` e `assistant-api`. A rota continua respondendo `200` com `degraded: true`.

## Opção 2: remover com git revert

O assistente entrou em quatro commits independentes. Cada um pode ser revertido sozinho, e os outros serviços continuam compilando, passando nos testes e subindo:

| Commit | Conteúdo | Efeito de reverter só este commit |
|---|---|---|
| `feat(assistant-api): ...` | Código do serviço e entrada no `docker-compose.yml` | O serviço some do Compose. O Gateway responde `503` em `/ws/assistant/**`. As chaves no Consul ficam sem uso. |
| `feat(gateway-api): ...` | Rota `/ws/assistant/**` e credencial de encaminhamento no Gateway | O Gateway deixa de expor a rota (`404`). O serviço continua no ar, mas só na rede interna. |
| `build(docker): ...` | `load-config.sh`, `.env.example` e Prometheus | O Consul deixa de cadastrar a chave do Gemini e a credencial do Gateway. A rota `/ws/assistant/**` passa a responder `503`. |
| `docs: ...` | README, API.md, README do serviço e este guia | Somente a documentação some. |

Para remover tudo, reverta os quatro commits, do mais novo para o mais antigo:

```bash
git log --oneline --grep="assistant" --grep="assistente" -i   # encontre os quatro commits
git revert <docs> <build-docker> <gateway> <assistant-api>
```

Depois dos quatro commits, o merge da `main` alterou arquivos do assistente (campos de estoque) e a documentação. Por isso o `git revert` pode apontar conflitos. Para o `assistant-api/`, apague a pasta (`git rm -r assistant-api`). Para `README.md` e `API.md`, remova somente os trechos do assistente.

Depois, atualize o ambiente:

```bash
docker compose -f docker/docker-compose.yml up -d --build --remove-orphans --force-recreate consul-config gateway-api
```

- `--remove-orphans` remove o container `assistant-api`, que não está mais no Compose.
- O rebuild do `gateway-api` remove a rota e a credencial de encaminhamento.

## Limpeza do ambiente local (opcional)

O `git revert` não apaga dados locais. Se quiser limpar tudo:

1. Apague a linha `GEMINI_API_KEY=` do `docker/.env`. Revogue a chave em [aistudio.google.com/apikey](https://aistudio.google.com/apikey) se não for usar mais.
2. Apague as chaves do Consul. O Consul em modo `-dev` perde essas chaves quando o container é recriado, mas você também pode apagá-las agora:

   ```bash
   docker exec consul consul kv delete -recurse config/assistant-api/
   docker exec consul consul kv delete config/gateway-api/gateway.security.assistant-downstream-token
   ```

3. Apague a credencial persistida no volume `auth_internal_secret`. O arquivo não faz mal se ficar, mas o `consul-config` não usa mais:

   ```bash
   docker run --rm -v docker_auth_internal_secret:/s alpine rm -f /s/gateway_assistant_downstream_token
   ```

   O nome do volume depende do nome do projeto do Compose (padrão: `docker_auth_internal_secret`). Confira com `docker volume ls`.

4. Apague a imagem: `docker image rm docker-assistant-api`.

O assistente não tem banco de dados, então não há volume de dados para apagar.
