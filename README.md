# 成果分析与权限看板

基于 **DataEase CE v3.3.1** 的独立二次开发版，由 [6Yolo6](https://github.com/6Yolo6) 维护。团队可以在同一套系统里制作、发布和查看看板。管理员按用户或角色分配权限，访问者从「我的看板」进入已发布的页面，筛选年份、联动图表、逐级查看成果明细。

[本版改动](https://github.com/6Yolo6/dataease/commit/33083481c43e7da69e43a8a7327b321a3af44b61) · [反馈问题](https://github.com/6Yolo6/dataease/issues) · [使用许可](#许可与来源)

## 看板示例

### 部门成果分析

按年份、人员范围和名次筛选部门。柱高表示总分，折线表示人均分。点击部门柱子，趋势图和类别占比会一起切换到该部门，再点击扇区可以查看下一级分类。

![部门成果分析示例，包含部门积分排名、年度成果趋势和成果类别占比](.github/images/department-analysis.png)

示例使用模拟部门和人员归属。人均分按所选范围内有记录的去重人数计算，与按在册人数计算的口径不同。

### 年度成果评分

堆叠柱展示各类成果的分数，折线展示年度总分同比。点击柱段可沿「分类 → 分支 → 子分支」下钻，横轴始终保留年份，方便比较同一分支在不同年份的变化。点击路径可逐级返回。上年缺少数据或总分为零时，同比显示为「—」。

<details>
<summary>查看年度评分与同比增长率示例</summary>

![年度成果评分示例，按年展示四类成果的堆叠得分及总分同比](.github/images/annual-scores.png)

</details>

上述看板来自联调环境。仓库提供应用源码和测试，演示看板、业务数据、数仓调度任务和 MCP 工具均单独管理。首次部署后需要连接自己的数据源、创建数据集并发布页面。

## 角色与入口

| 角色 | 登录入口 | 可执行的操作 |
| --- | --- | --- |
| 管理员 | 用户和授权 `#/access/index` | 创建或停用账号、重置密码、为用户或角色分配页面和数据集权限、查看操作记录 |
| 开发者 | 页面管理 `#/pages/index` | 在根目录创建仪表板和大屏，使用获授权的数据集编辑页面。发布、删除和导出需单独授权 |
| 访问者 | 我的看板 `#/boards/index` | 查看已获授权且已发布的看板，使用页面内配置的筛选、联动和钻取 |

页面授权与数据集授权分开管理。访问者打开看板时，服务端会核对当前账号、页面发布状态和组件绑定的数据集。撤销授权后，后续图表查询和筛选项查询都会重新校验权限。

## 从源码构建

以下命令适用于 Linux 或 macOS 的 Bash，使用 JDK 21、Maven 3.9、Node.js 24 和 npm 11。前端使用 `distributed` 构建模式，后端使用包含本版权限实现的 `standalone` 配置。

```bash
git -c core.autocrlf=false clone https://github.com/6Yolo6/dataease.git
cd dataease
mvn -B -f pom.xml install -Dmaven.test.skip=true
(
  cd core/core-frontend
  npm install
  npm run build:distributed
)
mvn -B -N -f core/pom.xml install -Dmaven.test.skip=true
mvn -B -f core/core-backend/pom.xml package -Pstandalone -Dmaven.test.skip=true
```

产物位于 `core/core-backend/target/CoreApplication.jar`。首次启动前配置独立的 MySQL 元数据库。升级已有实例时先备份元数据库，启动时应用会执行版本迁移。上述命令仅打包，权限和图表回归用例可分别查看 [CeAccessTest](core/core-backend/src/test/java/io/dataease/substitute/permissions/access/CeAccessTest.java) 和 [MixHandlerTest](core/core-backend/src/test/java/io/dataease/chart/charts/impl/mix/MixHandlerTest.java)。

## 许可与来源

本项目为非官方衍生版本。2026 年 12 月 30 日，本仓库在 DataEase CE v3.3.1 基础上提交了多用户授权、看板管理、受控查询、操作审计及堆叠柱线图钻取等改动。感谢 DataEase 原作者和所有上游贡献者。

上游版权 © 2025 FIT2CLOUD, Inc. 本项目沿用 [FIT2CLOUD Open Source License](LICENSE)，以 [GNU GPL v3](installer/LICENSE) 为基础并附加条件。使用 DataEase 前端时，须保留控制台及应用内原有的 Logo 和版权信息，禁止删除或修改。分发修改版时须保留许可及版权声明，标明修改内容和日期，履行相应的源码提供义务。第三方组件见 [第三方许可声明](THIRD-PARTY-NOTICES)。

**DataEase 官方地址**　[官方网站](https://dataease.io/) · [官方文档](https://docs.fit2cloud.com/dataease/) · [GitHub 源码](https://github.com/dataease/dataease) · [v3.3.1 原始许可](https://github.com/dataease/dataease/blob/v3.3.1/LICENSE)
