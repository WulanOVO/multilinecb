# Multiline Command Block（多行命令方块）

让命令方块与命令方块矿车真正支持多行命令。编辑器里的每一行都是一条独立命令，各自有语法高亮与命令补全。

方块里**不存**多行原文，只存一条对自动生成数据包的调用：

```
function __multilinecb__:block/<维度>_<x>_<y>_<z>
function __multilinecb__:minecart/<实体 UUID>
```

多行内容保存在游戏内存中，世界自动保存时写出到世界目录的 `datapacks/__multilinecb__/`，因此方块数据保持原版可读，卸载模组后已保存的函数仍能由原版执行。

## 环境

| 项目 | 版本 |
|---|---|
| Minecraft | 26.3 |
| Fabric Loader | ≥ 0.20.1 |
| Fabric API | 0.167.0+26.3 |
| Java | 25 |

## 构建与运行

```bash
./gradlew build       # 产物在 build/libs/
./gradlew runClient   # 启动开发客户端
```

## 使用

打开命令方块或命令方块矿车的编辑界面，输入框支持多行：

- `Enter` 换行；`Shift + 方向键` 选择；`Ctrl+A/C/X/V` 全选/复制/剪切/粘贴
- 光标所在行有命令补全弹窗，`Tab` 应用补全；其他行仍各自高亮
- 输入框底部有横向滚动条，右侧有纵向滚动条；横向滚轮也能滚动
- 保存时忽略尾部空行；有效内容回到一行时，自动生成函数会被移除

保存多行命令后聊天栏会显示“函数已创建/已更新，内容如下：…”，原版的“成功设置命令”提示对该类命令会隐藏。单行命令完全走原版逻辑。

设置多行命令后**立即可执行**：执行时优先命中内存缓存，无需等待数据包 reload。

## 实现结构

```
src/main/java/yibo/multilinecb/
  MultilineCommandBlock.java          模组入口
  MultilineCommandRegistry.java       内存缓存 + 数据包读写 + 函数 id 规则
  mixin/
    MinecraftServerMixin.java         世界加载时读缓存，自动保存时写数据包
    FunctionArgumentMixin.java        函数解析时优先用内存缓存
    LevelChunkRemovalMixin.java       方块实体移除时注销函数
    EntityRemovalMixin.java           矿车销毁时注销函数
    CommandBlockMessageMixin.java     隐藏原版成功提示

src/client/java/yibo/multilinecb/client/
  gui/
    MultilineCommandEdit.java         多行输入控件（绘制、选区、滚动、逐行解析）
    LineCommandSuggestions.java       单行的命令补全与高亮（基于原版 CommandSuggestions）
    CommandInput.java                 补全引擎与输入控件之间的接口
  mixin/
    AbstractCommandBlockEditScreenMixin.java  替换输入框、接管布局与渲染
    CommandBlockEditScreenMixin.java          方块坐标 → 函数 id
    MinecartCommandBlockEditScreenMixin.java  矿车 UUID → 函数 id
```

数据流：

```
打开 GUI → 从方块命令识别 __multilinecb__ 前缀 → 从缓存还原多行文本
编辑 → 点 Done → 多行则 register() 写入缓存并把 function 引用写回方块
执行 → FunctionArgument 解析时命中缓存 → 用 CommandFunction.fromLines 现场构建执行
自动保存 → writeToPack() 写 pack.mcmeta 与 function/*.mcfunction
删除方块 → unregister() 打墓碑 → 下次自动保存删对应文件
```

数据包结构：

```
<世界>/datapacks/__multilinecb__/
  pack.mcmeta                 min_format / max_format 取当前版本
  data/__multilinecb__/function/
    block/<维度>_<x>_<y>_<z>.mcfunction
    minecart/<UUID>.mcfunction
```

删除采用墓碑机制：只有显式注销的 key 才会在保存时删文件，缓存为空或未加载时不会清空数据包。mcfunction 目前只增不减（按墓碑删除）。

## GUI 布局调参

入口：`src/client/java/yibo/multilinecb/client/mixin/AbstractCommandBlockEditScreenMixin.java` 的 `initMultilineEditor()`。

| 变量 | 作用 |
|---|---|
| `lowerShift` | 下半区整体下移量 |
| `controlY = doneButton.getY() - 24` | 模式按钮与 Done/Cancel 的间距 |
| `previousRowY = controlY - 28` | “上一个输出”与模式按钮的间距 |
| `boxHeight = clamp(previousRowY - 80, 70, 170)` | 输入框高度；`-80` 控制框底到“上一个输出”的留白 |

标题与命令标签在 `extractLayeredRenderState()` 里固定为 y=20 / 40，输入框起始 Y 为 50。

## 已知限制

- **专用服 / 多人游戏不适用**：内存缓存是 JVM 静态状态。客户端设置命令时只写客户端缓存，服务端执行函数时查的是服务端缓存（为空），数据包也由服务端在保存时写出（内容同样为空）。当前版本只在单机/集成服（客户端与服务端同一 JVM）下验证过。要做多人支持，需要新增网络同步把缓存内容发到服务端。
- **首次生成的数据包需要世界保存后才会落盘**；卸载模组后要生效，需先触发一次自动保存并重载数据包/重进世界。
- **函数执行按标准 mcfunction 规则解析**：以 `#` 开头的行视为注释，`$` 开头按宏处理，行尾 `\` 会续行。作为普通命令书写时应避开这些开头。
- **函数 id 与方块绑定**：方块被移动、复制或结构方块粘贴后，id 由新坐标计算，旧函数不会被自动迁移。
- **缓存不持久化到模组配置**：唯一持久化手段是世界数据包；删除缓存项但尚未自动保存时崩溃，文件会残留到下次启动。
- **兼容性锁定 26.3**：mixin 注入点按 26.3 反编译源码确定，其他版本需要重新核对。

## 许可

CC0-1.0，见 [LICENSE](LICENSE)。
