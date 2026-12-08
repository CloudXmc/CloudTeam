import com.cloudxmc.cloudteam.service.PlayerSnapshotCache;
import com.cloudxmc.cloudteam.service.PlacedBlockTracker;
import java.util.*;
import java.util.concurrent.*;

/** 可控时序验证旧回调、退出、重连和停服，以及容量极限下保守防刷。 */
public final class CloudTeamCacheSafetyVerification {
    public static void main(String[] args) throws Exception {
        var cache = new PlayerSnapshotCache<String>();
        UUID uuid=UUID.randomUUID();
        Object old=cache.begin(uuid);Object fresh=cache.begin(uuid);
        check(cache.publish(uuid,fresh,"new"),"最新刷新不能提交");
        check(!cache.publish(uuid,old,"old")&&"new".equals(cache.get(uuid)),"旧查询覆盖新查询");
        Object beforeSelection=cache.begin(uuid);cache.put(uuid,"chosen");
        check(!cache.publish(uuid,beforeSelection,"previous"),"旧查询覆盖新职业选择");
        Object beforeQuit=cache.begin(uuid);cache.remove(uuid);
        check(!cache.publish(uuid,beforeQuit,"resurrected")&&cache.size()==0,"退出后缓存复活");
        Object rejoin=cache.begin(uuid);
        check(!cache.publish(uuid,beforeQuit,"old-session"),"快速重连混入旧回调");
        check(cache.publish(uuid,rejoin,"new-session"),"新会话无法提交");
        try(var pool=Executors.newFixedThreadPool(4)) {
            for(int round=0;round<300;round++) {
                UUID id=UUID.randomUUID();Object ticket=cache.begin(id);
                var write=pool.submit(()->cache.publish(id,ticket,"result"));
                var quit=pool.submit(()->cache.remove(id));
                write.get(5,TimeUnit.SECONDS);quit.get(5,TimeUnit.SECONDS);
                check(cache.get(id)==null,"退出与写入并发后残留缓存");
            }
        }
        Object stopping=cache.begin(uuid);cache.close();
        check(!cache.publish(uuid,stopping,"old-manager"),"停用服务仍可回写");
        cache.put(UUID.randomUUID(),"unexpected");
        check(cache.begin(uuid)==null&&cache.size()==0,"旧 manager 停用后又接收键");
        var placed=new PlacedBlockTracker<Integer>(1000,3600000);
        for(int i=0;i<100000;i++)placed.mark(i,1);
        check(placed.size()<=1000,"放置记录突破上限");
        check(placed.consume(99999,2),"溢出丢失的放置记录被当作天然方块");
        check(placed.consume(-1,2),"记录不完整期间仍发采集奖励");
        check(!placed.consume(-1,3600002),"饱和保护过期后不恢复");
        placed.clear();check(placed.size()==0,"停用未清空放置记录");
        var repeated=new PlacedBlockTracker<String>(2,10);
        repeated.mark("A",0);repeated.mark("B",1);repeated.mark("A",2);
        check(repeated.consume("A",11),"重复放置的最新时间丢失");
        check(!repeated.consume("B",11),"旧过期记录未删除");
        check(!repeated.consume("C",11),"未放置方块被错误标记");
        System.out.println("Cache safety PASS: stale read/selection/quit/rejoin/stop, concurrent cleanup, hard capacity, conservative overflow and expiry.");
    }
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
