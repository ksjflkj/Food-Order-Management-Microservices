# 小饿点餐 · 外卖订单管理微服务

小饿点餐是一套前后端分离的餐饮外卖平台。用户可以浏览门店、选购菜品和跟踪订单，商家通过工作台维护商品与处理订单，平台管理员负责审核、运营与异常处理。后端按业务拆分为 13 个可独立运行的 Java 服务，前端通过统一网关访问各服务。

## 功能

| 角色 | 入口 | 功能 |
| --- | --- | --- |
| 用户 | `/app` | 门店和菜品浏览、购物车、下单与支付、退款与售后、优惠券、积分、钱包、评价、通知与 AI 客服 |
| 商家 | `/merchant` | 入驻和门店信息、菜品分类与 SKU、接单与履约、营销和秒杀活动、经营统计、账单与提现 |
| 平台管理员 | `/admin` | 用户和商家管理、入驻与活动审核、订单查看、评价管理、售后与履约异常工作台 |

报价下单、自提、售后工作台、部分退款和提现等功能受对应服务的开关及业务配置控制。配置入口位于各服务的 `src/main/resources/application.yml`，前端入口也会读取对应的 `VITE_*` 开关。

## 架构

~~~mermaid
flowchart LR
    UI["Vue 3 前端"] --> GW["Spring Cloud Gateway"]
    GW --> APP["用户、商家、商品、订单等业务服务"]
    GW --> AI["AI 客服服务"]
    GW --> FLASH["秒杀服务"]
    GW -. 服务发现 .-> NACOS["Nacos"]
    APP -. 注册 .-> NACOS
    AI -. 注册 .-> NACOS
    FLASH -. 注册 .-> NACOS
    APP --> DB["MySQL 业务库"]
    APP --> REDIS["Redis"]
    FLASH --> MQ["RocketMQ"]
    AI --> MODEL["DeepSeek / OpenAI 兼容接口"]
~~~

- **前端**使用 Vue 3、Vite、Vue Router、Pinia、Axios、Element Plus、ECharts 和 SCSS。
- **后端**使用 Java 21、Spring Boot 4.0.8、Spring Cloud 2025.1.0、Spring Cloud Alibaba 2025.1.0.0、MyBatis-Plus 和 Spring AI。Spring Cloud OpenFeign 处理服务间 HTTP 调用。[后端 Maven 配置](backend/pom.xml)
- **基础设施**包括 Nacos 服务注册发现、MySQL 业务数据、Redis 缓存与会话，以及 RocketMQ 秒杀异步处理。AI 客服和站内通知通过 SSE 推送消息。

## 仓库结构

~~~text
.
├── frontend/
│   ├── src/                 # API 封装、路由、状态、页面、通用组件和样式
│   ├── public/              # 前端运行所需的公共静态资源
│   ├── package.json
│   ├── package-lock.json
│   └── vite.config.js
└── backend/
    ├── pom.xml              # Maven 聚合项目
    ├── common/              # 公共响应、鉴权、Feign 与日志配置
    ├── gateway-service/     # 网关与路由
    ├── *-service/           # 各业务服务，含可选的 Python AI 服务
    ├── init-sql/            # MySQL 建库建表与迁移 SQL
    └── contracts/           # Python AI 服务接口契约
~~~

## 服务与端口

| 模块 | 默认端口 | MySQL 库 | 职责 |
| --- | ---: | --- | --- |
| `gateway-service` | 9000 | — | API 路由、JWT 验证、身份透传、跨域和限流 |
| `auth-user-service` | 9101 | `user_db` | 注册登录、令牌刷新、用户资料、地址与用户管理 |
| `merchant-service` | 9102 | `merchant_db` | 门店、入驻审核、经营统计、结算与提现 |
| `product-service` | 9103 | `product_db` | 菜品分类、SKU、定价与库存 |
| `order-service` | 9104 | `order_db` | 购物车、订单报价、下单、履约及售后 |
| `marketing-service` | 9105 | `marketing_db` | 优惠券、活动、积分和兑换 |
| `review-service` | 9106 | `review_db` | 用户评价和商家回复 |
| `ai-chat-service` | 9107 | `ai_chat_db` | AI 客服对话、业务工具调用和流式响应 |
| `file-service` | 9108 | — | 图片上传、静态文件与私有售后凭证 |
| `payment-service` | 9109 | `payment_db` | 支付尝试、退款处理、资金冲正与对账 |
| `wallet-service` | 9110 | `wallet_db` | 钱包余额、扣款和退款流水 |
| `notification-service` | 9111 | `notification_db` | 站内通知与 SSE 推送 |
| `seckill-service` | 9114 | `seckill_db` | 秒杀活动、库存预留、异步落单与补偿 |
| `ai-engine-service` | 9115（示例） | — | 可选的 Python AI 推理试点 |

## 本地开发

### 1. 获取源码并准备环境

~~~bash
git clone https://github.com/ksjflkj/Food-Order-Management-Microservices.git
cd Food-Order-Management-Microservices
~~~

前端使用 Node.js 22.12 或更高版本及 npm。Java 服务使用 JDK 21 和 Maven 3.9.x。首次构建需要能访问 npm 和 Maven 依赖仓库。

| 基础设施 | 本地连接地址 | 准备事项 |
| --- | --- | --- |
| MySQL 8.x | `localhost:13306` | 服务配置默认使用此端口。若 MySQL 监听 `3306`，设置 `MYSQL_HOST_PORT=3306` |
| Redis 7.x | `localhost:6379` | 根据 Redis 的鉴权设置填写连接密码 |
| Nacos | `localhost:8848` | 启动服务发现并初始化登录账号。跨容器或主机访问时同时确认客户端 gRPC 端口可达 |
| RocketMQ | `localhost:9876` | 秒杀链路需要 NameServer 和 Broker。若 Broker 禁止自动建 Topic，提前创建 `seckill-order-topic` |

### 2. 初始化 MySQL

在**全新的开发实例**上，使用可建库、建表和执行迁移的账号按文件名顺序导入 [数据库 SQL](backend/init-sql/)。下面的命令从仓库根目录使用 Bash（Windows 可使用 Git Bash）执行。

~~~bash
export LC_ALL=C
for file in backend/init-sql/*.sql; do
  cat "$file"
  printf '\n'
done | mysql --host=127.0.0.1 --port=13306 --user=root --password \
  --default-character-set=utf8mb4
~~~

根据实际端口调整命令。为运行服务创建单独的应用账号，并按服务需要授予表级或库级权限。已有库只执行经核对的待迁移 SQL，执行前先备份。

### 3. 配置后端

在 `backend/` 创建本地 `.env`，从下面的配置开始。将尖括号中的内容替换成实际值。含密码或令牌的文件应留在本机。

~~~dotenv
MYSQL_HOST_PORT=13306
SPRING_DATASOURCE_USERNAME=foodorder_app
SPRING_DATASOURCE_PASSWORD=<MySQL 应用账号密码>
SPRING_DATA_REDIS_HOST=localhost
SPRING_DATA_REDIS_PORT=6379
SPRING_DATA_REDIS_PASSWORD=<Redis 密码，未启用鉴权时留空>
NACOS_SERVER_ADDR=localhost:8848
NACOS_USERNAME=<Nacos 用户名>
NACOS_PASSWORD=<Nacos 密码>
ROCKETMQ_NAME_SERVER=localhost:9876
CORS_ALLOWED_ORIGIN_PATTERN=http://localhost:5174
AUTH_ALLOWED_ORIGINS=http://localhost:5174
MANAGEMENT_ENDPOINTS_EXPOSURE=health,info
~~~

各服务默认连接各自的业务库。连接远程 MySQL 时，为每个服务进程分别设置 `SPRING_DATASOURCE_URL`，例如令用户服务的 JDBC URL 指向 `user_db`。若本机隔离的 MySQL 实例未启用 TLS，可在本地配置 `MYSQL_USE_SSL=false`。

网关明文令牌仅写入 `backend/.env.gateway`。下游通过 `.env` 中的 `GATEWAY_TOKEN_SHA256` 校验网关身份。每条 Feign 调用边还需要独立的 `<调用方>_TO_<被调用方>_INTERNAL_TOKEN`，同一条边的两端使用相同值，JWT 签发和校验则共用 `JWT_SECRET`。

下面的 PowerShell 7.2+ 命令可在 `backend/` 执行一次，从已上传的 YAML 读取变量名并生成随机凭据。它会保留 `.env` 中已填写的基础设施配置。

~~~powershell
if (-not (Test-Path -LiteralPath '.env')) {
    throw '请先创建 backend/.env 并配置基础设施'
}
$credentialPattern = '^(JWT_SECRET|GATEWAY_TOKEN_SHA256|[A-Z0-9_]+_TO_[A-Z0-9_]+_INTERNAL_TOKEN)='
if ((Test-Path -LiteralPath '.env.gateway') -or
    (Select-String -LiteralPath '.env' -Pattern $credentialPattern -Quiet)) {
    throw '已存在服务凭据，请沿用现有配置'
}

function New-FoodOrderSecret {
    [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32)).ToLowerInvariant()
}

$edgePattern = '\$\{([A-Z0-9_]+_TO_[A-Z0-9_]+_INTERNAL_TOKEN)(?=[:}])'
$edgeNames = @(
    Get-ChildItem -Path '*/src/main/resources/application*.yml' -File |
        Select-String -Pattern $edgePattern -AllMatches |
        ForEach-Object { $_.Matches } |
        ForEach-Object { $_.Groups[1].Value } |
        Sort-Object -Unique
)
if ($edgeNames.Count -eq 0) { throw '未找到服务间调用令牌的配置' }

$gatewayToken = New-FoodOrderSecret
$digest = [Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($gatewayToken))
$gatewayHash = [Convert]::ToHexString($digest).ToLowerInvariant()
$entries = @('', "JWT_SECRET=$(New-FoodOrderSecret)", "GATEWAY_TOKEN_SHA256=$gatewayHash")
$entries += @($edgeNames | ForEach-Object { "$_=$(New-FoodOrderSecret)" })
Add-Content -LiteralPath '.env' -Value $entries -Encoding utf8
Set-Content -LiteralPath '.env.gateway' -Value "GATEWAY_TOKEN=$gatewayToken" -Encoding utf8
~~~

本地需要管理后台账号时，在 `.env` 同时设置 `ADMIN_SEED_USERNAME` 和 `ADMIN_SEED_PASSWORD`，再启动用户服务。普通用户可在 `/auth/register` 注册。商家账号通过入驻和审核流程开通。

### 4. 构建并启动 Java 服务

执行打包后，从 `backend/` 在独立终端运行所需的服务。这样启动时会读取同目录的本地配置文件。

~~~bash
cd backend
mvn -B -ntp -Dmaven.test.skip=true package
~~~

先确认基础设施可用，再启动业务服务和网关。以下命令分别在 `backend/` 下的不同终端执行。其余服务沿用 `<模块>/target/<模块>-1.0-SNAPSHOT.jar` 格式。

~~~bash
java -jar auth-user-service/target/auth-user-service-1.0-SNAPSHOT.jar
java -jar merchant-service/target/merchant-service-1.0-SNAPSHOT.jar
java -jar product-service/target/product-service-1.0-SNAPSHOT.jar
java -jar gateway-service/target/gateway-service-1.0-SNAPSHOT.jar
~~~

登录和门店浏览可先用用户、商家、商品及网关联调。体验订单、钱包和支付时，还要启动相应服务以及调用链上使用的营销、通知等服务。确认目标服务均已注册到同一 Nacos 环境后，通过网关验证。

~~~bash
curl http://localhost:9000/api/public/system/health
curl http://localhost:9000/api/auth/ping
~~~

第一个请求提供网关公开的系统状态摘要，第二个请求用于检查用户服务的网关路由。

### 5. 启动前端

另开终端，从仓库根目录执行。

~~~bash
cd frontend
npm ci
npm run dev
~~~

打开 `http://localhost:5174`。Vite 会把 `/api` 和 `/static` 请求代理到 `http://localhost:9000`。若调整前端端口，同步更新后端的跨域和登录来源配置。[Vite 代理配置](frontend/vite.config.js)

生产前端使用 `npm run build` 生成 `frontend/dist/`。部署时让静态服务器将前端路由回退到 `index.html`，并反向代理 `/api` 和 `/static`。对 SSE 路由保留流式传输，关闭代理缓冲。对外入口使用 HTTPS，并按环境配置安全 Cookie 和允许的来源。

## 可选集成

| 能力 | 配置位置 | 说明 |
| --- | --- | --- |
| Java AI 客服 | `backend/ai-chat-service` | 配置 `DEEPSEEK_API_KEY`、`DEEPSEEK_BASE_URL` 和 `DEEPSEEK_MODEL`，由 Spring AI 对接模型。模型凭据仅保存在后端 |
| 地图选点 | `frontend/.env.local` | 配置 `VITE_AMAP_KEY` 和 `AMAP_SECURITY_JSCODE`。`AMAP_SECURITY_JSCODE` 仅供代理使用，保持无 `VITE_` 前缀。生产部署需要为 `/_AMapService` 提供对应的服务端代理 |
| Python AI 试点 | `backend/ai-engine-service` | 使用 Python 3.12 和 `uv.lock`。Java 侧通过 `python-ai-engine` profile、`AI_ENGINE_URL`、`AI_CHAT_TO_AI_ENGINE_INTERNAL_TOKEN` 与 `AI_ENGINE_PILOT_USER_IDS` 配置受控接入 |

要独立运行 Python 试点，在 `backend/ai-engine-service` 使用 `pyproject.toml` 要求的 uv 版本同步依赖。在该进程环境中设置独立的 `AI_CHAT_TO_AI_ENGINE_INTERNAL_TOKEN`，再运行以下命令。默认的 `fake` provider 用于本地验证，真实模型需要单独配置。接入 Java 时，Python 和 ai-chat-service 使用相同的边令牌。

~~~bash
uv python install
uv sync --frozen --no-dev
uv run --frozen --no-dev uvicorn foodorder_ai.app:create_app --factory --host 127.0.0.1 --port 9115
~~~

Python 的 `GET /health/live` 用于检查进程存活。接口结构见 [AI 引擎契约](backend/contracts/ai-engine/v1/openapi.json)。

## 接口与排查

| 网关路径 | 用途 |
| --- | --- |
| `/api/auth/**`、`/api/user/**` | 认证和用户资料 |
| `/api/order/**`、`/api/cart/**` | 订单和购物车 |
| `/api/payments/**`、`/api/wallet/**` | 支付与钱包 |
| `/api/seckill/**` | 秒杀活动与结果 |
| `/api/notifications/stream` | 站内通知 SSE |
| `/api/chat/**` | AI 客服，含独立流式路由 |
| `/api/upload/**`、`/static/**` | 上传和静态资源 |

完整路由按网关配置中的路径和顺序匹配。[网关配置](backend/gateway-service/src/main/resources/application.yml)

- **前端页面能打开但接口请求失败。** 核对 Vite 代理目标、网关端口以及业务服务在 Nacos 中的注册状态。
- **服务启动失败或调用返回 401/403。** 根据错误定位 JDBC、Redis、Nacos 连接或鉴权配置。检查网关令牌与下游 SHA-256 是否匹配，以及调用双方的逐边令牌是否一致。
- **接口提示表或字段不存在。** 核对当前服务连接的业务库及迁移 SQL，注意默认 MySQL 端口为 `13306`。
- **秒杀迟迟没有落单结果。** 检查 NameServer、Broker 地址、Topic、生产和消费组，以及订单服务和秒杀服务的注册与连通情况。
- **AI 对话或通知流中断。** 检查相应服务的模型或鉴权配置，并确认反向代理支持 SSE。
