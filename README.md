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
| **AWS Aurora/RDS** | `-Dspring.profiles.active=aws` | Aurora MySQL | seção **Conectando ao Amazon Aurora** abaixo |

Depois abra <http://localhost:8080>. Login inicial do ADM geral: **admin@admin / 123admin**
(no perfil `aws` a senha vem obrigatoriamente de `PLM_ADMIN_SENHA`). Conferir o banco: `GET /api/saude`.

## Conectando ao Amazon Aurora (MySQL) na AWS

O perfil **`aws`** (`application-aws.properties`) lê tudo de variáveis de ambiente, usa SSL e **não inicia sem as senhas**
(para nunca subir com a senha padrão `123admin`).

### 1. Criar o banco
1. Console AWS → **RDS → Create database** → **Standard create** → engine **Aurora (MySQL Compatible)** (compatível com MySQL 8).
2. Template **Dev/Test**; para economizar, **Serverless v2** (mínimo 0,5 ACU) ou uma instância pequena (`db.t3.medium`).
3. **DB cluster identifier:** `plm` · **Master username:** `admin` · defina uma senha forte e anote.
4. **Connectivity:** para testar do seu computador, *Public access = Yes*; em produção, *No* e a aplicação roda em uma EC2 da mesma VPC.
5. **Additional configuration → Initial database name:** `plm`.
6. Create database e aguarde ficar **Available**.

### 2. Liberar o acesso (Security Group)
RDS → seu cluster → **Connectivity & security** → clique no Security Group → **Edit inbound rules**:

| Tipo | Porta | Origem |
|---|---|---|
| MySQL/Aurora | 3306 | **My IP** (teste local) ou o Security Group da EC2 (produção) |

Nunca use `0.0.0.0/0` na porta 3306. Se o seu IP mudar, atualize a regra.

### 3. Copiar o endpoint
Na página do cluster, copie o **Writer endpoint**, por exemplo `plm.cluster-abc123.us-east-1.rds.amazonaws.com`.

### 4. Criar o usuário da aplicação (recomendado)
No MySQL Workbench, conecte no endpoint com o usuário `admin` e **SSL ligado** (aba *SSL* → *Require*) e rode:

```sql
CREATE DATABASE IF NOT EXISTS plm CHARACTER SET utf8mb4;
CREATE USER 'plm_app'@'%' IDENTIFIED BY 'TROQUE_POR_UMA_SENHA_FORTE';
GRANT ALL PRIVILEGES ON plm.* TO 'plm_app'@'%';
FLUSH PRIVILEGES;
```
Não crie tabelas: o sistema as cria sozinho na primeira execução.

### 5. Rodar no Eclipse
1. **Run → Run Configurations… → Java Application → ProjetoIntegradorApplication**.
2. Aba **Arguments → VM arguments:** `-Dspring.profiles.active=aws`
3. Aba **Environment → New…** e adicione:

| Variável | Valor |
|---|---|
| `PLM_DB_HOST` | Writer endpoint (passo 3) — **obrigatória** |
| `PLM_DB_USER` | `plm_app` — **obrigatória** |
| `PLM_DB_PASSWORD` | senha do passo 4 — **obrigatória** |
| `PLM_ADMIN_SENHA` | senha do ADM geral — **obrigatória** |
| `PLM_ADMIN_EMAIL` | e-mail do ADM (padrão `admin@admin`) |
| `PLM_DB_NAME` | padrão `plm` |
| `PLM_DB_PORT` | padrão `3306` |
| `PLM_DB_SSL_MODE` | padrão `REQUIRED` |
| `PLM_COOKIE_SECURE` | `true` quando o site estiver em HTTPS |
| `PLM_DDL_AUTO` | `update` (padrão); depois da 1ª execução use `validate` |

4. **Apply → Run.** No console deve aparecer `HikariPool-1 - Start completed` e `Started ProjetoIntegradorApplication`.

### 6. Conferir a conexão
Abra <http://localhost:8080/api/saude>. Esperado: `{"status":"ok","banco":"MySQL 8.0.x"}`.
Se vier `503`, a aplicação não alcançou o banco. No Workbench, atualize **Schemas**: devem existir `usuarios`, `registros` e `registro_campos` em `plm`.

### 7. Colocar no ar (EC2)
1. `mvn clean package -DskipTests` gera `target/projeto_integrador_pml-0.0.1-SNAPSHOT.jar`.
2. Crie uma **EC2** (Amazon Linux 2023, `t3.small`) na **mesma VPC** do Aurora e instale o Java: `sudo dnf install -y java-17-amazon-corretto`.
3. No Security Group do banco, troque a origem da porta 3306 pelo **Security Group da EC2**.
4. Copie o `.jar` para a EC2 e crie `/etc/plm.env` com as variáveis (`CHAVE=valor`, uma por linha).
5. Rode (ou crie um serviço systemd com `EnvironmentFile=/etc/plm.env`):
   `java -Dspring.profiles.active=aws -jar projeto_integrador_pml-0.0.1-SNAPSHOT.jar`
6. Libere a porta 8080 (ou 80/443 via Load Balancer) no Security Group da EC2.
7. **HTTPS:** coloque um Application Load Balancer com certificado do ACM e defina `PLM_COOKIE_SECURE=true`. O health check pode usar `GET /api/saude`.

### Problemas comuns

| Sintoma | Causa provável |
|---|---|
| `Could not resolve placeholder 'PLM_DB_HOST'` (ou `PLM_ADMIN_SENHA`) | Faltou uma variável obrigatória. |
| `Communications link failure` / timeout | Security Group sem o seu IP, cluster sem *Public access* ou endpoint errado. |
| `Access denied for user` | Usuário/senha incorretos ou usuário sem `GRANT` no banco `plm`. |
| `Unknown database 'plm'` | Crie o banco (passo 4); o usuário da aplicação normalmente não pode criá-lo. |
| Erro de SSL/certificado | Mantenha `PLM_DB_SSL_MODE=REQUIRED`. Para validar o certificado, use o *global-bundle.pem* da AWS com `VERIFY_CA`. |
| Todos são deslogados ao reiniciar | As sessões ficam em memória; os dados continuam no banco. |

### Boas práticas
* Não versione senhas (`.env` está no `.gitignore`). Em produção, guarde as credenciais no **AWS Secrets Manager** ou **Parameter Store**.
* Ative os **backups automáticos** do Aurora e **pare o cluster** quando não estiver usando (cobra por hora).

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
