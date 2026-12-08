# CloudTeam 0.12.36 CloudSkin 适配

用户确认 CloudSkin 玩家进入游戏后，其皮肤可被服务器内其他玩家看到。因此 CloudTeam 使用 Paper/Folia 暴露的玩家 profile 纹理作为权威来源：登录时采集、登录后延迟补采、退出时采集，并写入本地 `skin-cache/`；团队菜单在队长离线和服务器重启后可读取已保存的纹理。

同名 Mojang 皮肤可能与 CloudSkin 自定义皮肤不一致。本版本新安装默认关闭按名查询 Mojang 账号的回退，缓存未命中时显示默认头颅，待队长上线采集 CloudSkin profile 后自动使用正确纹理。已有服通过配置补齐保留原有 `lookup-by-name` 设置；建议 CloudSkin 服手动设为 `false`。自定义队标不受影响。

本版本只修改头像查询默认策略和说明，不更改数据库、比赛状态机或经济结算。验证：Maven 构建、离线 profile 纹理存储/重启读取与多人菜单应用测试沿用 0.12.35；需在服主真实 CloudSkin 接入环境确认 Bukkit profile 纹理确实与玩家所见皮肤一致。
