# VroomKit

VroomKit 是一个 Minecraft Java 版玩具车模组。第一个目标是在单人世界里放下小车、遥控试驾、收回小车，重新读档后还能开出同一辆。

**当前为内部测试版，支持单人遥控试驾。** 在匹配版本的 NeoForge 实例里，只需将一个 VroomKit JAR 放进 `mods` 目录。启动游戏，在模组列表中核对名称和版本，再新建一个单人测试世界。

进入世界后输入 `/vroomkit` 或 `/vroomkit help`，可以查看随包指南和更新记录。输入 `/vroomkit version` 可核对版本、运行环境和 JAR 文件名。这些操作无需开启作弊。首次准备好游戏、加载器和正常登录所需的资源后，指南可离线使用。

## 第一次开车

1. 在单人生存档的 2 × 2 合成格放入 **木板、铁锭、红石粉各一份**。将产出的短轴常规车盒放进背包，等提示已配对。每盒自带一辆原厂车和遥控器。也可以在允许命令的创造测试档从 **我的车库** 新建测试车，点击 **配对车盒**。
2. 主手拿着车盒，面向要去的方向，右键附近干燥的方块顶面。检查发光轮廓、车号和朝向，按 **K** 放车并接管。按 **J** 取消预览。
3. **W / S** 前进或倒车，**A / D** 转向，**空格** 刹车，前进时按住 **左 Ctrl** 加速。按 **V** 在人眼、跟车、车载之间切换，**F1** 隐藏或恢复界面。
4. 高速急转可能翻车。停稳后按 **N** 可以试翻，按 **R** 就地扶正。卡住时按 **R** 回退到最近的可用安全点。
5. **J** 退出遥控，车留在原处。拿着同一个车盒按 **K** 或右键可以继续驾驶。**B** 收车。若丢失了车盒，可在原车详情页先收回原车，再补配车盒。

上述按键为默认配置。移动沿用游戏设置，其余操作可在按键设置的 **VroomKit** 分类调整。试驾时人物留在原地，请选安全的站位。默认遥控距离为 24 格。出现距离或区块预警后可以减速掉头。触发制动保护时，退出并走近原车再继续。详见[遥控距离和中断](docs/garage.md#遥控距离和中断)。

## 在背包合成

输入 `/vroomkit` 选择 **合成与材料**，可查看全部 12 张常规配方。拿到相应材料后也能在原版配方书里查找。所有配方都能放进 2 × 2 格，位置不限，可以混用木板。

| 产物 | 材料 | 数量 |
| --- | --- | --- |
| 短轴常规车盒 | 木板、铁锭、红石粉 | 1 |
| 粗纹胎组 | 圆石、线、铁粒 | 1 |
| 硬地胎组 | 木板、线、铁粒 | 1 |
| 平头积木 | 木板、木棍 | 8 |
| 薄片 | 木板、纸 | 8 |
| 斜头积木 | 木板、圆石 | 4 |
| 弧盖 | 木板、黏土球 | 4 |
| 透明件 | 玻璃、铁粒 | 4 |
| 装饰灯 | 玻璃、红石粉、铁粒 | 2 |
| 贴花片 | 纸、线 | 4 |
| 小斜坡 | 木板×2、木棍、铁粒 | 2 |
| 停靠托盘 | 木板、红石粉、铁粒 | 1 |

车盒进入背包后自动绑定车号。背包已满时，请先腾出一格再快捷合成。若使用其他数据包后同一组材料出现不同产物，请先检查输出。整合包作者可以按 [配方目录](src/main/resources/data/vroomkit/recipe)中的同名文件覆盖配方，并同步调整解锁条件。

## 跑一遍试车房

在未向局域网开放的单人创造测试档中允许命令，站在平地上，向东南留出 17 × 13 格、高 5 格的空地。输入以下命令。

```text
/vroomkit room build ~2 ~ ~2
```

点击建造提示检查场地。想亲自开车，拿起配对车盒，按[花坛来信试驾步骤](docs/test-room.md#手动试驾)从西南侧的黄格出发。

想先看路线，点击 **选择试车路线 → 花坛来信**。底板会从黄格出发，绕过桌腿、穿过门洞、登上花坛并停稳。输入 `/vroomkit room stop` 可随时停止。

**建造会在世界中留下原版方块。** 请使用独立测试档或备份副本。试车底板是临时模型，不会动用车库里的原车。详见[七条路线和自定义输入](docs/chassis.md)与[试车房图纸](docs/test-room.md)。

## 试用本地车库

在允许命令的单人创造测试档中输入 `/vroomkit`，打开 **我的车库**。新建两辆同款车，列表里的短号能帮你区分它们。打开其中一辆，在 **改名与换色** 里保存修改。点击 **另存蓝图**，可以按保存时的设计再造一辆，新车有自己的车号。

选中车辆后，输入 `/vroomkit garage preview x y z`，把末尾三个参数换成桌面方块的坐标，就能预览该车的涂装。退出世界会清除当前选择，原车和蓝图留在这个存档中。生存模式可以查看和预览，测试车的创建、修改和另存需要创造模式及命令权限。

每个车盒只关联一辆原车。车盒同时充当手柄，放车和收车都不额外占用背包格。蓝图保存在当前世界。测试前请备份整个世界，遇到版本或数据错误时，按[车库存档与恢复说明](docs/garage.md)处理。

只想看看比例时，输入 `/vroomkit room sample x y z`，将最后三个参数换成支撑方块的坐标。样车长 0.50 格、宽 0.30 格，展示约 30 秒后消失。

## 本地构建

使用支持 BuildKit 和 Linux 容器的 Docker。在仓库根目录运行以下命令，无需在宿主机安装 JDK 或 Gradle。

```sh
docker build --output type=local,dest=dist .
```

首次构建会下载 JDK 镜像、Gradle 和游戏开发依赖。构建成功后，`dist/` 中的 `VroomKit-<版本>.jar` 是模组文件，`SHA256SUMS` 记录本次构建的文件名和校验值。换版本后请按清单选取对应文件。

在 Windows PowerShell 中核对 SHA-256 时，比较下面两条命令输出的散列值，字母大小写不影响结果。

```powershell
Get-Content .\dist\SHA256SUMS
Get-ChildItem -File .\dist\VroomKit-*.jar | Get-FileHash -Algorithm SHA256
```

在 Linux 中可以运行 `(cd dist && sha256sum -c SHA256SUMS)`。

## 云端构建

向 `main` 推送代码或提交拉取请求时，[GitHub Actions](https://github.com/gubaiovo/VroomKit/actions/workflows/build.yml) 会用同一份 [Dockerfile](Dockerfile) 构建，并在运行摘要中列出 JAR 文件名和 SHA-256。比较同一提交的本地和云端校验值，就能确认两个文件是否一致。

工作流默认只做验证。需要下载构建文件时，可手动运行并勾选保存选项。JAR 和校验文件会在公开仓库中保留 7 天。工作流不会创建 Release。

## 开发环境

- 原型使用 Minecraft Java 26.4、NeoForge 26.4.0.31-beta、64 位 JDK 25、ModDevGradle 2.0.150 和 Gradle Wrapper 9.2.1。
- [版本配置](gradle.properties)和[构建脚本](build.gradle)定义依赖。[公共入口](src/main/java/VroomKit/VroomKitMod.java)使用 Java 包名 `VroomKit`，模组标识和资源命名空间为 `vroomkit`。
- [依赖锁](gradle.lockfile)记录主程序和测试的编译、运行依赖。NeoForge 按系统选择的 epoll 和 kqueue 原生库单独处理。更改依赖时运行 `docker build --target locks --output type=local,dest=. .`，检查锁文件差异后再执行常规构建。
- Docker 构建在无图形环境中完成。需要调试游戏时，用 JDK 25 和项目 Wrapper 导入工程，在图形环境运行 `.\gradlew.bat runClient` 或 `./gradlew runClient`。使用独立测试档。验证安装时，另用干净实例加载生成的单个 JAR。

## 开发约定

每完成一项独立改动就提交一次。先用 `git diff` 和 `git diff --cached` 核对范围，排错时也先检查这两处差异。提交信息遵循 [Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/)，例如 `feat(room): add a reproducible test course`。

## 第三方文件

工程参考 [NeoForge 26.4 MDK](https://github.com/NeoForgeMDKs/MDK-26.4-ModDevGradle)。模板和 Wrapper 的授权见 [模板许可](TEMPLATE_LICENSE.txt)、[Gradle 许可](GRADLE-LICENSE.txt)和 [Gradle 声明](GRADLE-NOTICE.txt)。
