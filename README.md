# PLM – Gestão Inteligente do Ciclo de Vida de Produtos

Projeto integrador unificado: **front-end** (HTML, CSS, JavaScript) + **back-end** (Java / Spring Boot) + **banco MySQL**,
conforme a metodologia do relatório. A aplicação inteira roda em um único processo: o Spring Boot serve as páginas
(`src/main/resources/static`) e a API REST (`/api/...`).

## Como executar

1. Instale Java 17+, Maven e MySQL 8.
2. Ajuste, se necessário, usuário/senha do MySQL (padrão `root` / `root`):
   `PLM_DB_USER`, `PLM_DB_PASSWORD` (ou edite `src/main/resources/application.properties`).
   O banco `plm` e as tabelas são criados automaticamente.
3. `mvn spring-boot:run` e abra <http://localhost:8080>.
4. Login inicial do ADM geral: **admin@admin / 123admin** (troque com `plm.admin.email` / `plm.admin.senha`
   no `application.properties` *antes da primeira execução*, ou altere a senha em produção).

`mvn test` usa H2 em memória (não precisa de MySQL).

## Mapa: relatório → sistema

| Objetivo do relatório | Onde está |
|---|---|
| Digitalizar o funil de inovação (ideias, testes de receita, novos produtos) | Páginas Ideias → Projetos → Produtos → Receitas → Testes → Compras → Marketing → Liberação final |
| Proteger informações (controle de acesso e permissões) | Perfis Colaborador / Gerente / ADM geral + departamentos, validados no servidor (`Permissoes`); formulação e arquivos de receitas só para Produção, P&D, Qualidade e ADM |
| Dashboards com KPIs em tempo real | `pages/dashboard.html` (atualiza a cada 30 s) ← `GET /api/dashboard` |
| Automatizar aprovações entre departamentos | Fluxo de solicitações em Aprovações; etapas só liberam a seguinte após aprovação |
| Usabilidade, portabilidade, baixo custo | Interface Bootstrap, um único `.jar`, exportação CSV de cada módulo e dos KPIs |
| Time-to-market (Carter, 2012) | KPI = dias entre o cadastro da ideia e a liberação final do produto |

## O que mudou ao unir os dois projetos

* **Back-end (aula 11)** guardava `Produto` e `VersaoReceita` em memória. Agora tudo persiste em MySQL (JPA) e o
  modelo foi generalizado: `Produto` e `VersaoReceita` viraram os módulos *produtos* e *receitas* da tabela `registros`
  (campos específicos em `registro_campos`). A numeração automática de versões, a regra "produto finalizado não aceita
  novas receitas" e o enum `EtapaCiclo` (usado no funil do dashboard) foram mantidos.
* **Front-end** guardava tudo no `localStorage`. Agora consome a API e a sessão é do servidor (cookie HttpOnly);
  senhas com PBKDF2.
* Ajustes para seguir o relatório:
  * Adicionados **dashboard de KPIs** e **exportação de relatórios (CSV)** – previstos no relatório e inexistentes antes.
  * O produto só vira **Lançado** na *Liberação final* (antes mudava ao aprovar o teste de Qualidade).
  * Testes da Qualidade passam a ser aprovados pelo **Gerente de Produção** (antes nenhum perfil conseguia aprová-los e o fluxo travava).
  * A versão da receita é numerada automaticamente (v1, v2…), não digitada.
  * Regras de validação do back-end (nome ≥ 3 caracteres, descrição obrigatória) aplicadas às etapas.
  * Removida a nota "primeiro cadastro vira ADM": o ADM geral é criado pelo servidor.

## API (resumo)

`POST /api/auth/login|registrar|logout`, `GET /api/auth/me` ·
`GET /api/registros` · `POST|PUT|DELETE /api/registros/{modulo}[/{id}]` ·
`POST /api/registros/{modulo}/{id}/enviar-aprovacao` · `POST /api/registros/{modulo}/{id}/nova-versao` ·
`POST /api/aprovacoes/{id}/decisao` · `POST /api/lixeira/{chave}/restaurar` · `DELETE /api/lixeira` ·
`GET /api/dashboard` · `GET /api/relatorios/{modulo|dashboard}`

Módulos: `ideias, projetos, produtos, receitas, testes, compras, marketing, aprovacoes, liberacoes` (e `usuarios` para o ADM).

## Observação

`docs/evidencias-aula11/` guarda os prints de teste (Thunder Client) da API antiga `/produtos`, mantidos como histórico.
