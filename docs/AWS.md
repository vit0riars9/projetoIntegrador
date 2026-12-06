# Conectando o PLM ao Amazon Aurora (MySQL) na AWS

O back-end já vem pronto: o perfil **`aws`** (`src/main/resources/application-aws.properties`) lê tudo de
variáveis de ambiente, usa SSL na conexão, pool de conexões ajustado e **não inicia sem as senhas**
(para nunca subir com a senha padrão).

## 1. Criar o banco na AWS

1. Console AWS → **RDS → Create database**.
2. Método **Standard create**, engine **Aurora (MySQL Compatible)**, versão compatível com MySQL 8.
3. Template **Dev/Test** (mais barato) e, se quiser economizar, **Aurora Serverless v2** (capacidade mínima 0,5 ACU)
   ou uma instância pequena (`db.t3.medium`/`db.t4g.medium`).
4. **DB cluster identifier:** `plm`. **Master username:** `admin`. Defina uma senha forte e anote.
5. **Connectivity**
   * Para **testar do seu computador (Eclipse)**: *Public access = Yes*.
   * Para **produção**: *Public access = No* e rode a aplicação em uma EC2 da mesma VPC.
6. **Security group:** crie um novo (ex.: `plm-db-sg`).
7. Em **Additional configuration**, preencha *Initial database name* com `plm` (cria o banco já com utf8mb4).
8. Create database e aguarde ficar **Available** (alguns minutos).

## 2. Liberar o acesso (Security Group)

RDS → seu cluster → aba **Connectivity & security** → clique no Security Group → **Edit inbound rules**:

| Tipo | Porta | Origem |
|---|---|---|
| MySQL/Aurora | 3306 | **My IP** (para testar do seu PC) ou o Security Group da EC2 (produção) |

Nunca use `0.0.0.0/0` na porta 3306. Se o seu IP mudar, atualize a regra.

## 3. Pegar o endpoint

Na página do cluster, copie o **Writer endpoint**, algo como
`plm.cluster-abc123xyz.us-east-1.rds.amazonaws.com`.

## 4. Criar o usuário da aplicação (recomendado)

No MySQL Workbench, conecte com o endpoint + usuário `admin` + **SSL ligado** (aba *SSL*: *Use SSL = Require*) e rode:

```sql
CREATE DATABASE IF NOT EXISTS plm CHARACTER SET utf8mb4;   -- se não criou no passo 1.7
CREATE USER 'plm_app'@'%' IDENTIFIED BY 'TROQUE_POR_UMA_SENHA_FORTE';
GRANT ALL PRIVILEGES ON plm.* TO 'plm_app'@'%';
FLUSH PRIVILEGES;
```

Não crie tabelas: o sistema as cria sozinho na primeira execução (`ddl-auto=update`).

## 5. Rodar no Eclipse com o Aurora

1. **Run → Run Configurations… → Java Application → ProjetoIntegradorApplication.**
2. Aba **Arguments → VM arguments:**
   ```
   -Dspring.profiles.active=aws
   ```
3. Aba **Environment → New…** e adicione (valores do `.env.example`):

   | Variável | Valor |
   |---|---|
   | `PLM_DB_HOST` | o Writer endpoint do passo 3 |
   | `PLM_DB_USER` | `plm_app` |
   | `PLM_DB_PASSWORD` | a senha do passo 4 |
   | `PLM_ADMIN_SENHA` | a senha do ADM geral (`admin@admin`, ou o e-mail em `PLM_ADMIN_EMAIL`) |

   Opcionais: `PLM_DB_NAME` (padrão `plm`), `PLM_DB_PORT` (3306), `PLM_DB_SSL_MODE` (REQUIRED), `PLM_ADMIN_EMAIL`.
4. **Apply → Run.** No console deve aparecer `HikariPool-1 - Start completed` e `Started ProjetoIntegradorApplication`.

## 6. Conferir a conexão

Abra <http://localhost:8080/api/saude>. Resposta esperada:

```json
{"status":"ok","banco":"MySQL 8.0.x"}
```

Se vier `503`, a aplicação não alcançou o banco (veja a tabela de problemas abaixo). No Workbench, atualize o
painel **Schemas**: devem existir `usuarios`, `registros` e `registro_campos` dentro de `plm`.

## 7. Colocar a aplicação no ar (EC2)

1. Gere o pacote: `mvn clean package -DskipTests` → `target/projeto_integrador_pml-0.0.1-SNAPSHOT.jar`.
2. Crie uma **EC2** (Amazon Linux 2023, `t3.small`) na **mesma VPC** do Aurora e instale Java 17: `sudo dnf install -y java-17-amazon-corretto`.
3. No Security Group do banco, troque a origem da porta 3306 pelo **Security Group da EC2**.
4. Copie o `.jar` para a EC2 e crie `/etc/plm.env` com as variáveis (uma por linha, `CHAVE=valor`).
5. Rode (ou crie um serviço systemd com `EnvironmentFile=/etc/plm.env`):
   ```
   java -Dspring.profiles.active=aws -jar projeto_integrador_pml-0.0.1-SNAPSHOT.jar
   ```
6. Libere a porta 8080 (ou 80/443 via Load Balancer) no Security Group da EC2.
7. **HTTPS:** ponha um Application Load Balancer com certificado do ACM na frente e defina `PLM_COOKIE_SECURE=true`.
   O health check do ALB pode usar `GET /api/saude`.

## Problemas comuns

| Sintoma | Causa provável |
|---|---|
| `Could not resolve placeholder 'PLM_DB_HOST'` (ou `PLM_ADMIN_SENHA`) | Faltou uma variável de ambiente obrigatória. |
| `Communications link failure` / timeout | Security Group sem o seu IP, cluster sem *Public access*, ou endpoint errado. |
| `Access denied for user` | Usuário/senha incorretos, ou usuário criado sem `GRANT` no banco `plm`. |
| `Unknown database 'plm'` | Crie o banco (passo 4) — no Aurora o usuário da aplicação normalmente não pode criá-lo. |
| `SSL ... not enabled` / erro de certificado | Mantenha `PLM_DB_SSL_MODE=REQUIRED`. Para validar o certificado, baixe o *global-bundle.pem* da AWS e use `VERIFY_CA` com `trustCertificateKeyStoreUrl`. |
| Login funciona e some após reiniciar | Sessões ficam em memória; reiniciar a aplicação desloga todos (os dados continuam no banco). |

## Boas práticas

* Não versione senhas (`.env` está no `.gitignore`). Em produção, guarde as credenciais no **AWS Secrets Manager** ou no *Parameter Store*.
* Depois da primeira execução, use `PLM_DDL_AUTO=validate` para o Hibernate não alterar mais o esquema.
* Ative **backups automáticos** do Aurora e, se não estiver em uso, **pare o cluster** (o Aurora cobra por hora).
