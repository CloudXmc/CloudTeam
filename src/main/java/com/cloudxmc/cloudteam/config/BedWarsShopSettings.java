package com.cloudxmc.cloudteam.config;

import com.cloudxmc.cloudteam.competition.BedWarsItems;
import com.cloudxmc.cloudteam.competition.BedWarsRound;
import com.cloudxmc.cloudteam.gui.MenuSound;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;

/** 商品与界面均从独立中文菜单加载；不允许运行任意支付命令。 */
public record BedWarsShopSettings(Menu goods, Menu upgrades, List<Category> categories,
                                  List<Product> products, List<Upgrade> upgradeList) {
    public record Menu(String title,int size,Material filler,String fillerName,List<String> fillerLore,
                       Material back,String backName,List<String> backLore,int backSlot,MenuSound open,MenuSound click,
                       Material summary,String summaryName,List<String> summaryLore) { }
    public record Category(String id,int slot,Material icon,String name) { }
    public record Product(String id,String category,Material material,int amount,Material currency,int price,
                          String name,List<String> lore,String action,int level,int armorWeight,String enchant,int enchantLevel,
                          String potion,int potionSeconds,int potionAmplifier) { }
    public record Upgrade(BedWarsRound.Upgrade kind,int slot,Material material,String name,List<String> lore,List<Integer> costs) { }
    public static BedWarsShopSettings load(JavaPlugin plugin) {
        var g = ConfigDefaults.load(plugin,"menus/起床物资商店.yml");
        var u = ConfigDefaults.load(plugin,"menus/起床团队强化.yml");
        List<Category> categories = new ArrayList<>(); List<Product> products = new ArrayList<>(); List<Upgrade> upgrades = new ArrayList<>();
        var section = g.getConfigurationSection("categories");
        if (section != null) for (String key : section.getKeys(false)) {
            var s=section.getConfigurationSection(key); categories.add(new Category(key,s.getInt("slot"),material(s,"material",Material.BRICKS),s.getString("name",key)));
        }
        section=g.getConfigurationSection("products");
        if (section != null) for(String key:section.getKeys(false)) {
            var s=section.getConfigurationSection(key); Material currency=material(s,"currency",Material.IRON_INGOT);
            if (!BedWarsItems.CURRENCIES.contains(currency)) throw new IllegalArgumentException("商品货币无效："+key);
            products.add(new Product(key,s.getString("category","blocks"),material(s,"material",Material.STONE),Math.clamp(s.getInt("amount",1),1,64),currency,
                    Math.clamp(s.getInt("price",1),1,4096),s.getString("name",key),List.copyOf(s.getStringList("lore")),s.getString("action","ITEM"),
                    Math.clamp(s.getInt("level",0),0,4),Math.clamp(s.getInt("armor-weight",s.getInt("level",0)),0,4),s.getString("enchant",""),Math.clamp(s.getInt("enchant-level",1),1,5),
                    s.getString("potion",""),Math.clamp(s.getInt("potion-seconds",30),1,180),Math.clamp(s.getInt("potion-amplifier",0),0,2)));
        }
        sortArmorByWeight(products);
        section=u.getConfigurationSection("upgrades");
        if(section!=null) for(String key:section.getKeys(false)) {
            var s=section.getConfigurationSection(key); var kind=BedWarsRound.Upgrade.valueOf(key.toUpperCase(Locale.ROOT));
            var costs=s.getIntegerList("costs");
            int max=switch(kind){ case PROTECTION,FORGE->4;case HASTE->2;default->1;};
            if(costs.isEmpty() || costs.size()>max || costs.stream().anyMatch(c->c<1 || c>4096)) throw new IllegalArgumentException("强化价格无效："+key);
            upgrades.add(new Upgrade(kind,s.getInt("slot"),material(s,"material",Material.DIAMOND),s.getString("name",key),List.copyOf(s.getStringList("lore")),List.copyOf(costs)));
        }
        if(categories.size()!=7 || products.size()>70 || upgrades.size()!=6) throw new IllegalArgumentException("商店分类需为7项、强化6项、商品最多70项");
        for(var c:categories) if(c.slot()<10 || c.slot()>16 || products.stream().filter(p->p.category().equals(c.id())).count()>10) throw new IllegalArgumentException("分类位置或商品数量错误："+c.id());
        for (var product : products) {
            if (categories.stream().noneMatch(category -> category.id().equals(product.category())))
                throw new IllegalArgumentException("商品分类不存在：" + product.id());
            if (!Set.of("ITEM", "ARMOR", "FIREBALL", "WIND_CHARGE", "TNT", "POTION", "BRIDGE_EGG", "RESCUE_PLATFORM", "TRACKING_COMPASS").contains(product.action())
                    || product.action().equals("ARMOR") && (product.armorWeight() < 1 || product.armorWeight() > 3))
                throw new IllegalArgumentException("商品行为或护甲档位无效：" + product.id());
        }
        if(categories.stream().map(Category::slot).distinct().count()!=7 || upgrades.stream().map(Upgrade::slot).distinct().count()!=6)
            throw new IllegalArgumentException("商店按钮槽位重复");
        for(var upgrade:upgrades) if(upgrade.slot()<10 || upgrade.slot()>34 || upgrade.slot()%9==0 || upgrade.slot()%9==8)
            throw new IllegalArgumentException("强化按钮须在菜单中间");
        return new BedWarsShopSettings(menu(g,54),menu(u,45),List.copyOf(categories),List.copyOf(products),List.copyOf(upgrades));
    }
    /** 旧配置新增护甲可能追加到末尾；同分类的护甲固定从低到高，其他商品位置不动。 */
    private static void sortArmorByWeight(List<Product> products) {
        for (String category : products.stream().map(Product::category).distinct().toList()) {
            var armor = products.stream().filter(p -> p.category().equals(category) && p.action().equals("ARMOR"))
                    .sorted(Comparator.comparingInt(Product::armorWeight)).iterator();
            for (int index = 0; index < products.size(); index++) {
                var product = products.get(index);
                if (product.category().equals(category) && product.action().equals("ARMOR")) products.set(index, armor.next());
            }
        }
    }
    private static Material material(ConfigurationSection s,String key,Material fallback){var m=Material.matchMaterial(s.getString(key,fallback.name()));return m==null?fallback:m;}
    private static Menu menu(ConfigurationSection s,int size){
        int backSlot = s.getInt("back.slot", size - 5);
        if (backSlot < size - 9 || backSlot >= size)
            throw new IllegalArgumentException("商店返回按钮必须位于最后一行");
        return new Menu(s.getString("title",""),size,
            material(s,"filler.material",Material.WHITE_STAINED_GLASS_PANE),s.getString("filler.name",""),List.copyOf(s.getStringList("filler.lore")),
            material(s,"back.material",Material.ARROW),s.getString("back.name",""),List.copyOf(s.getStringList("back.lore")),backSlot,
            MenuSound.parse(s.getString("sounds.open","BLOCK_NOTE_BLOCK_PLING:0.55:1.35")),MenuSound.parse(s.getString("sounds.click","UI_BUTTON_CLICK:0.55:1.2")),
            material(s,"summary.material",Material.NETHER_STAR),s.getString("summary.name",""),List.copyOf(s.getStringList("summary.lore")));}
}
