# PLM – Gestão Inteligente do Ciclo de Vida de Produtos

Projeto integrador: **front-end** (HTML, CSS, JavaScript + Bootstrap) + **back-end** (Java / Spring Boot) + **banco MySQL**
(local, H2 simulado ou **Amazon Aurora**). Tudo roda em um único processo: o Spring Boot serve as páginas
(`src/main/resources/static`) e a API REST (`/api/...`).

## Como executar

Escolha **um** dos perfis (Eclipse: *Run Configurations → Arguments → VM arguments*):

| Perfil | VM argument | Banco | Guia |
|---|---|---|---|
| H2 (teste rápido, sem instalar nada) | `-Dspring.profiles.active=h2` | memória (some ao parar) | — |
| MySQL local | *(nenhum)* | MySQL em `localhost:3306` (`root`/`root` por padrão) | variáveis `PLM_DB_USER`, `PLM_DB_PASSWORD` |
| **AWS Aurora/RDS** | `-Dspring.profiles.active=aws` | Aurora MySQL | **`docs/AWS.md`** e `.env.example` |

Depois abra <http://localhost:8080>. Login inicial do ADM geral: **admin@admin / 123admin**
(no perfil `aws` a senha vem obrigatoriamente de `PLM_ADMIN_SENHA`). Conferir o banco: `GET /api/saude`.

## Quem faz o quê

| Perfil / departamento | Acesso e ações |
|---|---|
| **Colaborador P&D** | Cadastra ideias e projetos e envia para aprovação |
| **Gerente P&D** | Aprova ou reprova ideias e projetos |
| **Colaborador Produção** | Cadastra produtos e receitas (versões v1, v2…) e **testa** as receitas; envia produtos e testes para aprovação |
| **Gerente Produção** | Aprova ou reprova produtos e **testes de receita** |
| **Gerente Compras / Marketing** | Registram a análise de Compras e a de Marketing (concluem sem aprovação) |
| **ADM geral** | Usuários (criar, trocar perfil/departamento, desligar), liberação final, lixeira; vê todo o fluxo mas não opera as etapas |

Regras principais: cada departamento acessa só as próprias páginas; ninguém aprova o que criou; teste reprovado devolve
a receita para ajustes e permite criar a próxima versão; teste aprovado trava as versões; produto só vira **Lançado** na
liberação final. Dados técnicos das receitas (medidas e arquivos) só chegam ao navegador de Produção e do ADM.

## Mapa: relatório → sistema

| Objetivo do relatório | Onde está |
|---|---|
| Digitalizar o funil de inovação | Ideias → Projetos → Produtos → Receitas → Testes → Compras → Marketing → Liberação final |
| Proteger informações (acesso e permissões) | Perfis + departamentos validados no servidor (`Permissoes`), dados de receitas restritos |
| Dashboards com KPIs em tempo real | `pages/dashboard.html` (atualiza a cada 30 s) ← `GET /api/dashboard` |
| Automatizar aprovações entre departamentos | Solicitações em Aprovações; cada etapa só libera a seguinte depois de aprovada |
| Usabilidade, portabilidade, baixo custo | Interface Bootstrap, um único `.jar`, exportação CSV por módulo e dos KPIs |
| Time-to-market (Carter, 2012) | KPI = dias entre o cadastro da ideia e a liberação final |

## Configurações de segurança (`application.properties`)

* `plm.admin.email` / `plm.admin.senha` – conta do ADM geral criada na primeira execução. **Troque a senha.**
* `plm.cadastro.permite-gerente` (padrão `true`) – a tela de cadastro deixa escolher o perfil Gerente. Em produção, prefira `false`
  (então só o ADM cria gerentes).
* `plm.senha.redefinicao-sem-verificacao` (padrão `false`) – "Esqueci minha senha" sem e-mail de confirmação permitiria trocar
  a senha de qualquer conta; por isso fica **desligado** (ligado só no perfil `h2`, para demonstrações). Nunca atua no ADM geral.

## API (resumo)

`POST /api/auth/login|registrar|redefinir-senha|logout`, `GET /api/auth/me`, `PUT /api/auth/perfil` ·
`GET /api/registros` · `POST|PUT|DELETE /api/registros/{modulo}[/{id}]` ·
`POST /api/registros/{modulo}/{id}/enviar-aprovacao` · `POST /api/registros/receitas/{id}/nova-versao` ·
`POST /api/aprovacoes/{id}/decisao` · `POST /api/lixeira/{id}/restaurar` · `DELETE /api/lixeira` ·
`GET /api/dashboard` · `GET /api/relatorios/{modulo|dashboard}` · `GET /api/saude`

Módulos: `ideias, projetos, produtos, receitas, testes, compras, marketing, aprovacoes, liberacoes` (e `usuarios` para o ADM).

## Testes

`mvn test` usa H2 em memória (não precisa de MySQL).

`docs/evidencias-aula11/` guarda os prints de teste (Thunder Client) da API antiga `/produtos`, mantidos como histórico.
