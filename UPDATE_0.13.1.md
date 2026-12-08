# 团队系统 0.13.1 更新说明

停服替换CloudTeam JAR后启动，旧默认菜单会先备份再调整；缺失配置/语言自动补齐。备份保存在插件目录upgrade-backups/0.13.1/，商品费用和已保存物资池不变。

配置包附三页菜单、比赛配置、起床规则、语言文件作为参考。服务器已自定义价格/文案时，优先让插件自动迁移，手动替换完整YML会应用包内默认值。

## 资源点选择器

需要cloudteam.admin，赛场空闲且大圈、小圈已经保存。

```
/cloudteam arena generatortool red
/cloudteam arena generatortool blue
/cloudteam arena generatortool green
/cloudteam arena generatortool yellow
/cloudteam arena generatortool aqua
/cloudteam arena generatortool white
/cloudteam arena generatortool pink
/cloudteam arena generatortool gray
/cloudteam arena generatortool diamond 1
/cloudteam arena generatortool emerald 1
```

手持对应指南针右键小圈内的实心地面，上方两格留空。选择后自动保存，地面上1格生成物品，上2格显示全息字。基地资源点同时产铁金，钻石/绿宝石可按不同编号设置多个点。重复位置拒绝，同类型同编号在新位置选择会移动该点。

```
/cloudteam arena remove-generator diamond-1
/cloudteam arena remove-generator red
```

全息字开关和距离在config/bedwars.yml的generators.hologram，文案在messages.yml的bedwars.generator-hologram。等待开赛不产资源，开始后显示刷新倒计时。

## 地图与命令保护

参赛者只能在小圈施工，只能拆本局放置的方块；敌床是规则例外。大圈外环禁止参赛者放置、破坏，原地图不会被比赛爆炸拆除。管理员场地编辑保留原施工权限，参赛后同样受比赛规则限制。

所有参赛者继续禁止指令。圈内其他玩家（含管理员）的死亡回传命令也受限，常见back、dback、cmi back等默认已列出；自定义插件命令可加到config/team-competition.yml的blocked-death-return-commands，支持命名空间及Bukkit注册别名。

## 三个菜单

- 起床物资商店：分类同排，商品按数量居中。
- 起床团队强化：上下各三项，战力和基地分开，底部居中返回。
- 比赛物资管理：顶部切固定/随机；底部保存、返回、清空当前池。点背包复制到当前池，点模板删除。切页保留编辑，保存两池一起提交。

管理员物资菜单仍为/cloudteam arena rewards，不加入普通玩家菜单。
