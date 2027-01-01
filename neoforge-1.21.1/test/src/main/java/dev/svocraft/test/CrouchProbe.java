package dev.svocraft.test;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody;
import io.github.thefakedevs.taczextras.gameplay.body.BodyTrace;
import io.github.thefakedevs.taczextras.gameplay.body.StandingBody;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import java.nio.file.Path;
import java.util.*;

public final class CrouchProbe {
    static final boolean TEST = Boolean.getBoolean("svo.crouch.test");
    static final boolean MEASURE = Boolean.getBoolean("svo.crouch.raw");
    static final boolean PICTURES = Boolean.getBoolean("svo.crouch.capture");
    static final boolean EXTRA = Boolean.getBoolean("svo.crouch.extra");
    record Shot(String name, String item, int pitch, int turn, boolean aim, boolean move) {}
    static final List<Shot> shots = new ArrayList<>();
    static void pose(String name,String item,int pitch,int turn,boolean aim,boolean move) {
        shots.add(new Shot(name,item,pitch,turn,aim,move));
    }
    static void init() {
        for (String id:new String[]{"empty","item","ak74m","glock_17","sbw"}) pose(id,id,0,0,false,false);
        for (String id:new String[]{"ak74m","glock_17"}) pose(id+"-ads",id,0,0,true,false);
        for (String id:new String[]{"empty","ak74m","glock_17","sbw"}) pose(id+"-turn",id,-27,38,false,false);
        for (String id:new String[]{"empty","ak74m","glock_17","sbw"}) pose(id+"-walk",id,0,0,false,true);
        for (String id:new String[]{"ak74m","glock_17"}) pose(id+"-walk-ads",id,0,0,true,true);
        if (EXTRA) {
            if (MEASURE) shots.clear();
            for(String id:new String[]{"empty","sbw","ak74m","glock_17"}) {
                pose(id+"-sweep",id,0,0,false,false);
                if(id.equals("ak74m") || id.equals("glock_17")) pose(id+"-sweep-ads",id,0,0,true,false);
            }
        }
        if(EXTRA){
            for(String id:new String[]{"sbw-glock","sbw-svd","sbw-m4"}) pose(id,id,0,0,false,false);
            for(String id:new String[]{"svd","m4a1","m870","deagle","m107"}) pose(id,id,0,0,false,false);
            for (String id:new String[]{"empty","ak74m","glock_17","sbw"}) pose(id+"-down",id,48,-34,false,false);
            for (String id:new String[]{"ak74m","glock_17","svd"}) pose(id+"-up-ads",id,-32,-47,true,false);
        }
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,CrouchProbe::history);
        NeoForge.EVENT_BUS.addListener(CrouchProbe::pre);
        NeoForge.EVENT_BUS.addListener(CrouchProbe::post);
        NeoForge.EVENT_BUS.addListener(CrouchProbe::end);
    }

    static volatile int stage=-1,ready=-2;
    static int tick,st, samples, lastTick, realCrouch, transition;
    static volatile boolean serverCrouching;
    static volatile int confirmed;
    static final boolean WIDE = Boolean.getBoolean("svo.crouch.wide");
    static final Matrix4f root=new Matrix4f();
    static final Map<ModelPart,Integer> parts=new IdentityHashMap<>();
    static final String[] names={"head","torso","rightArm","leftArm","rightLeg","leftLeg"};
    static PlayerBody body;
    static float partial, yaw;
    public static boolean measuring, front;
    static String pending;
    static final Map<String,long[]> stats=new TreeMap<>();
    static final Set<String> done=new HashSet<>();
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static void client(Minecraft mc,int ticks){
        var p=mc.player;
        if(stage<0){
            mc.options.hideGui=true;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.getToasts().clear();
            mc.setWindowActive(true);
            mc.mouseHandler.grabMouse();
            mc.options.keyShift.setDown(true);
            if(!MEASURE)mc.getEntityRenderDispatcher().setRenderHitBoxes(true);
            stage=0;
        }
        if(stage==shots.size()){
            mc.options.keyUp.setDown(false);
            if (!MEASURE && transition < 48) {
                boolean low = (transition/12)%2 == 1;
                mc.options.keyShift.setDown(low);
                ++transition;
                if (transition%12==0) {
                    var current = PlayerBody.forHits(p);
                    check(current!=null && current.crouching()==low && current.standing()!=low, "transition client "+transition);
                    check(serverCrouching==low, "transition server "+transition);
                    check(Math.abs(p.getBbHeight()-(low?1.5:1.8))<.001 && Math.abs(p.getBbWidth()-.6)<.001, "physical box changed");
                    System.out.println("SHIFT PASS "+transition+" "+p.getPose()+" "+p.getBbWidth()+"x"+p.getBbHeight());
                }
                return;
            }
            mc.options.keyShift.setDown(false);
            check(MEASURE||confirmed==shots.size(),"missing server poses "+confirmed);
            check(done.size()==shots.size()*6,"missing render "+done.size());
            System.out.println("CROUCH RESULTS "+shots.size()+" cases "+done.size()+" parts "+samples+" frames "+realCrouch+" server ticks");
            stats.forEach((key,v)->System.out.printf(Locale.ROOT,"FIT %s %d %d %d %.5f %.5f %.5f%n",key,v[0],v[1],v[2],v[3]/1e6/(v[2]/125),v[4]/1e6,v[5]/1e6));
            stats.forEach((key,v)->{
                double ratio=Math.min(v[0],v[1])/(double)v[2];
                check(ratio>=(key.contains("-walk")?.97:.985),"render fit "+key+" "+ratio);
                check(v[5] < 35000,"corner error "+key+" "+v[5]/1e6);
            });
            System.out.println("CROUCH DONE");
            stage++;
            mc.stop();
            return;
        }
        if(stage!=ready||stage>=shots.size())return;
        Shot s=shots.get(stage);
        tick++;
        mc.options.keyShift.setDown(true);
        mc.options.keyUp.setDown(s.move && tick>=5);
        if(s.name.contains("sweep") && tick>=16){
            int pitch = (tick-16)*5-85;
            p.setXRot(pitch);
            p.xRotO=pitch;
        }
        if(s.turn!=0){
            p.yHeadRot=p.yHeadRotO=s.turn;
            p.yBodyRot=p.yBodyRotO=0;
            p.setYRot(s.turn);p.yRotO=s.turn;
        }
        if(!MEASURE && tick>=18 && !s.name.contains("sweep"))reportPose("CLIENT",s,p);
        if(tick==18) {
            System.out.println("CROUCH STATE "+s.name+" "+p.getPose()+" "+p.isCrouching()+" "+p.getMainHandItem().getItem()+" aim="+IGunOperator.fromLivingEntity(p).getSynAimingProgress()+" speed="+p.walkAnimation.speed());
            check(p.getPose()==Pose.CROUCHING && p.isCrouching(),"shift not active");
        }
        if(tick==26 && PICTURES) {front=false; pending=s.name+"-side";}
        if(tick==30 && PICTURES) {front=true; pending=s.name+"-front";}
        if(tick>=(s.name.contains("sweep")?51:s.move?55:33) && pending==null){
            mc.options.keyUp.setDown(false);
            tick=0; stage++;
        }
    }

    static void server(ServerPlayer p,int tick){
        if(tick==2){
            p.serverLevel().setDayTime(6000);
            p.serverLevel().setWeatherParameters(12000,0,false,false);
            p.serverLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false,p.server);
            p.serverLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false,p.server);
        }
        int i=stage;
        if (i==shots.size() && !MEASURE) {
            var current=PlayerBody.forHits(p);
            if(current!=null)serverCrouching=current.crouching();
            return;
        }
        if(i<0||i>=shots.size())return;
        var s=shots.get(i);
        var gun=IGunOperator.fromLivingEntity(p);
        if(ready!=i){
            st=0;gun.aim(false);
            // Keep the walk distance continuous across scenes, including changes of gear.
            p.connection.teleport(i==0?.5:p.getX(),-60,i==0?.5:p.getZ(),0,s.pitch);
            p.yHeadRot=p.yHeadRotO=p.yBodyRot=p.yBodyRotO=0;
            p.getInventory().setItem(0,switch(s.item){
                case "empty" -> ItemStack.EMPTY;
                case "item" -> new ItemStack(Items.BREAD);
                case "sbw-glock" -> new ItemStack(com.atsuishio.superbwarfare.init.ModItems.GLOCK_17.get());
                case "sbw-svd" -> new ItemStack(com.atsuishio.superbwarfare.init.ModItems.SVD.get());
                case "sbw-m4" -> new ItemStack(com.atsuishio.superbwarfare.init.ModItems.M_4.get());
                case "sbw" -> new ItemStack(com.atsuishio.superbwarfare.init.ModItems.AK_47.get());
                default -> GunItemBuilder.create().setId(ResourceLocation.parse("tacz:"+s.item))
                    .setFireMode(FireMode.SEMI).setCount(1).setAmmoCount(3).setAmmoInBarrel(true).build(p.registryAccess());
            });
            ready=i;
        }
        ++st;
        if(st>=5 && s.aim)gun.aim(true);
        if(p.getPose()==Pose.CROUCHING)realCrouch++;
        if(!MEASURE && st>=14 && !s.name.contains("sweep"))reportPose("SERVER",s,p);
        if(st==20 && !MEASURE) {
            var current=PlayerBody.forHits(p);
            check(current!=null && current.crouching() && p.getPose()==Pose.CROUCHING,"server crouch "+s.name);
            double width=current.boxes().get(2).bounds.getXsize();
            check(Math.abs(width-(WIDE?4:3)*.9375/16)<.00001,"server arm width "+width);
            confirmed++;
        }
        if(st==20)System.out.println("SERVERPOSE "+s.name+" "+p.getPose()+" speed="+StandingBody.gait(p).speed(p)+" aim="+gun.getSynAimingProgress());
    }

    // Pair samples by the actual accepted player position. No pose data is sent across the connection.
    static void reportPose(String side, Shot shot, net.minecraft.world.entity.player.Player p) {
        reportPose(side,shot,p,PlayerBody.forHits(p,1),p.getX(),p.getZ());
    }
    private static void history(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.getGameProfile().getName().equals("SvoPackDemo")) return;
        int i=stage;
        if(i<0||i>=shots.size()||i!=ready||st<14||MEASURE)return;
        var s=shots.get(i);
        if(!s.move)return;
        var ta = com.tacz.guns.util.HitboxHelper.getBoundingBox(p,0);
        var sb = com.atsuishio.superbwarfare.tools.HitboxHelper.getBoundingBox(p,0);
        if (BodyTrace.hasSnapshot(ta)) reportPose("TACZ",s,p,BodyTrace.forShot(p,ta),ta.getCenter().x,ta.getCenter().z);
        if (BodyTrace.hasSnapshot(sb)) reportPose("SBW",s,p,BodyTrace.forShot(p,sb),sb.getCenter().x,sb.getCenter().z);
    }
    static void reportPose(String side, Shot shot, net.minecraft.world.entity.player.Player p,PlayerBody b,double x,double z) {
        if(b==null || !b.crouching()) return;
        var line=new StringBuilder("OBS ").append(side).append(' ').append(shot.name)
                .append(' ').append(x).append(' ').append(z)
                .append(' ').append(StandingBody.gait(p).phase(p,1)).append(' ').append(b.yaw());
        for(var box:b.boxes()) {
            var c=box.centre;
            line.append(' ').append(c.x).append(' ').append(c.y).append(' ').append(c.z);
        }
        System.out.println(line);
    }
    static void pre(RenderPlayerEvent.Pre e){
        if(e.getEntity()!=Minecraft.getInstance().player || stage<0 || stage>=shots.size() || stage!=ready || tick<2)return;
        if(lastTick==e.getEntity().tickCount)return;
        lastTick=e.getEntity().tickCount;
        var p=Minecraft.getInstance().player;
        var s=shots.get(stage);
        partial=e.getPartialTick();
        body=PlayerBody.forHits(p,partial);
        float bodyYaw=Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot);
        float headYaw=Mth.rotLerp(partial,p.yHeadRotO,p.yHeadRot);
        yaw=s.item.equals("empty")||s.item.equals("item")||s.item.equals("sbw")?bodyYaw:headYaw;
        if(body!=null)yaw=body.yaw();
        if(tick>=16&&!MEASURE)check(body!=null,"missing "+s.name);
        parts.clear();
        var m=e.getRenderer().getModel();
        parts.put(m.head,0);parts.put(m.body,1);parts.put(m.rightArm,2);parts.put(m.leftArm,3);parts.put(m.rightLeg,4);parts.put(m.leftLeg,5);
        var offset=e.getRenderer().getRenderOffset(p,partial);
        root.identity().rotateY(yaw*Mth.DEG_TO_RAD).translate((float)offset.x,(float)offset.y,(float)offset.z)
            .mul(new Matrix4f(e.getPoseStack().last().pose()).invert());
        measuring=true;
        samples++;
    }
    static void post(RenderPlayerEvent.Post e) {
        if(e.getEntity()==Minecraft.getInstance().player)measuring=false;
    }
    static void end(RenderFrameEvent.Post evt){
        if(pending==null)return;
        try(var shot=Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())){
            shot.writeToFile(Path.of("crouch-"+pending+".png"));
        }catch(Exception e){throw new AssertionError(e);}
        pending=null;
    }
    public static void measure(ModelPart mp,PoseStack stack,List<ModelPart.Cube> cubes){
        var num=parts.remove(mp);
        if(num==null||cubes.isEmpty())return;
        var skin=cubes.getFirst();
        var p=Minecraft.getInstance().player;
        Shot s=shots.get(stage);
        String id=s.name+" "+names[num];
        var matrix=new Matrix4f(root).mul(stack.last().pose());
        var centre=matrix.transformPosition(new Vector3f(skin.minX+skin.maxX,skin.minY+skin.maxY,skin.minZ+skin.maxZ).mul(1/32f));
        var rot=new Matrix4f(matrix).scale(1,-1,-1).getUnnormalizedRotation(new Quaternionf());
        var a=rot.getEulerAnglesZYX(new Vector3f()).mul(Mth.RAD_TO_DEG);
        a.x=(float)Math.toDegrees(Math.atan2(-matrix.m12(),-matrix.m22()));
        var gait=StandingBody.gait(p);
        if(MEASURE||tick==25||s.move){
            System.out.printf(Locale.ROOT,"MODEL %s %d %.5f %d %.4f %.4f %.5f %.4f %.4f %.4f %.5f %.5f %.5f %.4f %.4f %.4f %.5f %.5f %.5f %.2f %.2f %.2f%n",
                id,tick,partial,p.tickCount,gait.phase(p,partial),p.walkAnimation.speed(partial),p.walkAnimation.position(partial),
                IGunOperator.fromLivingEntity(p).getSynAimingProgress(),yaw,p.getXRot(),
                matrix.m30(),matrix.m31(),matrix.m32(),a.z,a.y,a.x,centre.x,centre.y,centre.z,skin.maxX-skin.minX,skin.maxY-skin.minY,skin.maxZ-skin.minZ);
        }
        if(tick < (s.name.contains("sweep") ? 16 : 18))return;
        done.add(id);
        if(MEASURE)return;
        if(num==2 || num==3)check(Math.abs(skin.maxX-skin.minX-(WIDE?4:3))<.0001,"render arm width "+(skin.maxX-skin.minX));
        var b=body.boxes().get(num);
        var q=b.rotation();
        var inv=new Matrix4f(matrix).invert();
        var o=new Vector3f((float)b.centre.x,(float)b.centre.y,(float)b.centre.z);
        int hit=0,inside=0;
        for(int i=1;i<10;i+=2)for(int j=1;j<10;j+=2)for(int k=1;k<10;k+=2){
            var v=matrix.transformPosition(new Vector3f(skin.minX+(skin.maxX-skin.minX)*i*.1f,
                  skin.minY+(skin.maxY-skin.minY)*j*.1f,skin.minZ+(skin.maxZ-skin.minZ)*k*.1f).mul(1/16f)).sub(o);
            q.transformInverse(v);
            if(b.bounds.contains(v.x,v.y,v.z))hit++;
            var t=new Vector3f((float)b.bounds.getXsize()*(i-5)*.1f,(float)b.bounds.getYsize()*(j-5)*.1f,(float)b.bounds.getZsize()*(k-5)*.1f);
            q.transform(t);t.add(o);inv.transformPosition(t).mul(16);
            if(t.x>=skin.minX&&t.x<=skin.maxX&&t.y>=skin.minY&&t.y<=skin.maxY&&t.z>=skin.minZ&&t.z<=skin.maxZ)inside++;
        }
        double maxEdge=0;
        for(int i=0;i<8;i++){
            // Map matching corners in model and player spaces; the Y/Z axes are reversed.
            var v=matrix.transformPosition(new Vector3f((i&1)==0?skin.minX:skin.maxX,(i&2)==0?skin.minY:skin.maxY,
                    (i&4)==0?skin.minZ:skin.maxZ).mul(1/16f));
            var h=new Vector3f((float)((i&1)==0?b.bounds.minX:b.bounds.maxX),(float)((i&2)==0?b.bounds.maxY:b.bounds.minY),
                    (float)((i&4)==0?b.bounds.maxZ:b.bounds.minZ));
            q.transform(h);h.add(o);
            maxEdge=Math.max(maxEdge,v.distance(h));
        }
        long[] counts=stats.computeIfAbsent(id,key->new long[6]);
        counts[5]=Math.max(counts[5],Math.round(maxEdge*1e6));
        counts[0]+=hit;counts[1]+=inside;counts[2]+=125;
        long diff=Math.round(centre.distance(o)*1e6);counts[3]+=diff;counts[4]=Math.max(counts[4],diff);
        if(hit<120||inside<120)System.out.printf(Locale.ROOT,"ERRORFIT %s %d %.5f %.4f %d %d %.5f%n",id,tick,partial,gait.phase(p,partial),hit,inside,diff/1e6);
    }
}
