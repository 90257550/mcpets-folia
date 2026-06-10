# MCPets — Folia 兼容分支

基于 [Nocsy-Workshop/mcpets](https://github.com/Nocsy-Workshop/mcpets) 的 Folia 兼容版本。

## 改动

- 新增 `FoliaCompat` 工具类，运行时检测 Folia 并走区域调度器
- 全局替换 `BukkitRunnable` / `Bukkit.getScheduler()` 为 Folia 兼容调用
- `plugin.yml` 添加 `folia-supported: true`

## 我自己在 Folia 上测试过了，能跑。
