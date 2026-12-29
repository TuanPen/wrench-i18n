# 发布到私服与私有依赖消费

本仓库核心库（`wrench-i18n-types`、`wrench-i18n-protocol`、`wrench-i18n-core`、`wrench-i18n-runtime`、`wrench-i18n-gateway-hook`）可发布到 Nexus/Artifactory 等 Maven 私服；控制台与业务服务通过私服依赖，无需本地 `mvn install` 组件仓库。

## 1. 发布内容

- 发布：父 POM 与 5 个可发布构件（`types`、`protocol`、`core`、`runtime`、`gateway-hook`），同时自动附加 `-sources.jar`（根 POM 配置 `maven-source-plugin`）。控制台显式依赖 `types`/`protocol`/`core`，`runtime` 仅 test scope。
- 不发布：`wrench-i18n-sidecar-app`（可执行 fat jar，已设置 `maven.deploy.skip=true`），通过镜像/构建包交付。

## 2. 私服凭据配置

发布目标地址由 POM 属性提供（默认 `http://127.0.0.1:8081/repository/maven-releases/` 与 `.../maven-snapshots/`），凭据按仓库 id `wrench-releases` / `wrench-snapshots` 在 `~/.m2/settings.xml` 配置：

```xml
<settings>
  <servers>
    <server>
      <id>wrench-releases</id>
      <username>${env.NEXUS_USER}</username>
      <password>${env.NEXUS_PASSWORD}</password>
    </server>
    <server>
      <id>wrench-snapshots</id>
      <username>${env.NEXUS_USER}</username>
      <password>${env.NEXUS_PASSWORD}</password>
    </server>
  </servers>
</settings>
```

> 注意：如果本机 Maven 全局 `conf/settings.xml` 或 `~/.m2/settings.xml` 的 profile 中配置了 `altReleaseDeploymentRepository` / `altSnapshotDeploymentRepository`（例如 `rdc` profile），Maven deploy 会优先使用该地址而忽略 POM 的 `distributionManagement`。发布到自有私服前请移除该配置，或使用独立 `-s`/`-gs` settings 文件。

## 3. 发布命令

快照版（`pom.xml` 当前版本 `1.0.0-SNAPSHOT`）：

```bash
mvn -B -DskipTests deploy \
  -Dmaven.repo.release.url=https://nexus.example.com/repository/maven-releases/ \
  -Dmaven.repo.snapshot.url=https://nexus.example.com/repository/maven-snapshots/
```

正式版：

```bash
mvn -B versions:set -DnewVersion=1.0.0 -DgenerateBackupPoms=false
mvn -B -DskipTests deploy \
  -Dmaven.repo.release.url=https://nexus.example.com/repository/maven-releases/ \
  -Dmaven.repo.snapshot.url=https://nexus.example.com/repository/maven-snapshots/
```

本地验证（无需外部网络，发布到文件仓库）：

```bash
mvn -B -DskipTests deploy \
  -Dmaven.repo.release.url=file:///tmp/wrench-repo/releases \
  -Dmaven.repo.snapshot.url=file:///tmp/wrench-repo/snapshots
```

## 4. 控制台/业务方从私服消费

控制台根 POM 提供 `private-repo` profile（定义 `wrench-releases` / `wrench-snapshots` 两个远程仓库，并在本机 settings 中取同名 server 凭据）：

```bash
mvn -B -Pprivate-repo \
  -Dwrench-i18n.version=1.0.0 \
  -Dmaven.repo.release.url=https://nexus.example.com/repository/maven-releases/ \
  -Dmaven.repo.snapshot.url=https://nexus.example.com/repository/maven-snapshots/ \
  clean package
```

- 组件版本由控制台根 POM 的 `<wrench-i18n.version>` 控制（默认 `1.0.0-SNAPSHOT`），发布正式版后改为对应版本号即可；
- 控制台显式依赖 `wrench-i18n-types`/`wrench-i18n-protocol`/`wrench-i18n-core`（`wrench-i18n-runtime` 仅 test scope）；业务项目直接依赖所需组件或 `wrench-i18n-gateway-hook`（版本 `1.0.0` 等），仓库与凭据配置方式同上。

## 5. CI/CD 发布流水线

- 组件仓库 `.github/workflows/release.yml`：推送 `v*` tag（或手动触发）时，按 tag 名设置版本（`v1.0.0` → `1.0.0`），执行 `mvn deploy` 发布到私服，并构建推送数据面镜像 `ghcr.io/<owner>/wrench-i18n-sidecar:<tag>`，同时上传 Trivy CycloneDX SBOM。
- 控制台仓库 `.github/workflows/release.yml`：推送 `v*` tag 时构建推送控制台镜像 `ghcr.io/<owner>/wrench-i18n-console:<tag>`。
- 控制台 CI `.github/workflows/ci.yml`：配置了私服 Secrets 时自动使用 `-Pprivate-repo` 从私服拉取组件；未配置时回退为检出并本地安装组件仓库。

GitHub Secrets：

| Secret | 说明 |
|---|---|
| `MAVEN_REPO_RELEASE_URL` | 私服 releases 仓库地址（同时作为是否启用私服依赖的开关） |
| `MAVEN_REPO_SNAPSHOT_URL` | 私服 snapshots 仓库地址（缺省回退到 release 地址） |
| `MAVEN_REPO_USERNAME` | 私服发布账号 |
| `MAVEN_REPO_PASSWORD` | 私服发布密码/Token |

## 6. 集成测试（Testcontainers）

控制台仓库 `wrench-i18n-console-admin/src/test/java/vip/changpeng/myi18n/console/e2e/ConsoleSidecarE2ETest.java` 使用 Testcontainers 启动 MySQL 8 与 Redis 7，并在同进程启动数据面运行时上下文，覆盖：

- Flyway 空库自动迁移、控制台健康检查、管理员登录、未登录拒绝；
- 命名空间/词条/映射集/规则配置，未审校发布校验拦截、批量审校；
- 发布 v1 → 分发 pointer/manifest/blob 校验（gzip 分片解压断言）→ 数据面同步 → 中英文转换与字段映射/日期格式化；
- 修改译文 → 审校 → 发布 v2 → 数据面热更新生效 → 版本 Diff；
- 回滚 v1、应急总闸原因必填与开启后统一英文渲染（无 `$i18n{}` 标记）、关闭恢复；
- 审计记录、译员角色越权拒绝（`code=4003`）。

运行方式（需要 Docker，未安装 Docker 时测试自动跳过）：

```bash
cd ../wrench-i18n-console
mvn -B -pl wrench-i18n-console-admin -am test -Dtest=ConsoleSidecarE2ETest \
  -DfailIfNoTests=false -Dsurefire.failIfNoSpecifiedTests=false
```

当前实测耗时约 90 秒（含 Testcontainers 启动与上下文初始化）。
