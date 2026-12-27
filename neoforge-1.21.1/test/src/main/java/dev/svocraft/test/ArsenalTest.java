package dev.svocraft.test;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.*;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.builder.*;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.entity.shooter.*;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.util.time.GunTime;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Runtime audit in an isolated offline demo with the pack's actual gun and attachment indices. */
public final class ArsenalTest {
    private static final Map<String,String> SHOP = new LinkedHashMap<>();
    private static final boolean NATURAL=Boolean.getBoolean("svo.arsenal.natural");
    private static final boolean NO_SLOT=Boolean.getBoolean("svo.arsenal.noSlot");
    private static volatile int renderedFrames;
    static {
        SHOP.put("ak47", "AUTO 30 muzzle_brake_cyclone_d2 scope_acog_ta31 stock_ak12");
        SHOP.put("ai_awp", "SEMI 5 scope_standard_8x");
        SHOP.put("sks_tactical", "SEMI 25 ammo_mod_hp grip_rk6 muzzle_brake_trex scope_vudu stock_ak12");
        SHOP.put("rpk", "AUTO 75 extended_mag_3 muzzle_compensator_trident stock_ak12");
        SHOP.put("m1911", "SEMI 7");
        SHOP.put("m4a1", "AUTO 30 muzzle_compensator_trident sight_552 stock_m4ss");
        SHOP.put("aug", "AUTO 39 extended_mag_2 muzzle_brake_cthulhu");
        SHOP.put("m249", "AUTO 200 extended_mag_3");
        SHOP.put("p90", "AUTO 50");
        SHOP.put("ump45", "AUTO 25 muzzle_silencer_mirage sight_t2");
        SHOP.put("db_long", "SEMI 2");
        SHOP.put("glock_17", "SEMI 17");
    }
    private record Case(ResourceLocation id, FireMode mode, boolean shop, ResourceLocation part) {
        Case(ResourceLocation id, FireMode mode, boolean shop) {this(id,mode,shop,null);}
        String label() {return id.getPath()+"-"+part.getPath();}
        boolean matches(ItemStack stack) {
            var name=stack.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
            return name!=null && label().equals(name.getString());
        }
    }
    private static final List<Case> matrix = new ArrayList<>(), photos = new ArrayList<>();
    private static volatile boolean start, done;
    private static volatile int display = -1, captured = -1;
    private static int ticks, row = -1, shots, prev, phase, passed, tested, pairs, missing, reloads;
    private static int held, shown = -1, aimed;
    private static volatile int request;
    private static ShootResult result;
    private static boolean ads;
    private static ItemStack stack;
    private static final Set<String> render = new TreeSet<>();
    private static ResourceLocation id(String key) {return ResourceLocation.fromNamespaceAndPath("tacz",key);}
    private static void log(String s) {System.out.println("ARSENAL " + s);}
    public static void register(){
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, ArsenalTest::server);
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, ArsenalTest::render);
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, e -> {
            if(start && !e.getLevel().isClientSide() && e.getEntity() instanceof EntityKineticBullet) shots++;
        });
    }
    private static void init(ServerPlayer p) {
        p.server.setDifficulty(net.minecraft.world.Difficulty.PEACEFUL,true);
        p.connection.teleport(.5,-60,-5.5,0,0);
        p.serverLevel().setDayTime(2400);
        p.getFoodData().setFoodLevel(20);
        for(int x=-14;x<=14;x++) for(int y=0;y<6;y++){
            var b = (y==5 || x%6==0) ? Blocks.POLISHED_DEEPSLATE : Blocks.STONE_BRICKS;
            if(y<3 && x%6!=0) b=Blocks.MOSSY_STONE_BRICKS;
            if(x%6==0 && y==2) b=Blocks.TARGET;
            p.serverLevel().setBlock(new BlockPos(x,-60+y,27),b.defaultBlockState(),2);
        }
        for(var e:new TreeMap<>(SHOP).entrySet()){
            var trial = new Case(id(e.getKey()),FireMode.valueOf(e.getValue().split(" ")[0]),true);
            photos.add(trial);
            matrix.add(trial);
        }
        var entries = new ArrayList<>(TimelessAPI.getAllCommonGunIndex());
        entries.sort(Map.Entry.comparingByKey());
        for(var e:entries){
            for(var mode:e.getValue().getGunData().getFireModeSet()) matrix.add(new Case(e.getKey(),mode,false));
        }
        log("INDEX guns="+entries.size()+" ammo="+TimelessAPI.getAllCommonAmmoIndex().size()+" attachments="+TimelessAPI.getAllCommonAttachmentIndex().size()+" cases="+matrix.size());
        if(NO_SLOT) {
            photos.clear();
            matrix.clear();
            var parts=new ArrayList<>(TimelessAPI.getAllCommonAttachmentIndex());
            parts.sort(Map.Entry.comparingByKey());
            for(var e:entries){
                var mode=e.getValue().getGunData().getFireModeSet().getFirst();
                var s=GunItemBuilder.create().setId(e.getKey()).setFireMode(mode).setCount(1).build(p.registryAccess());
                var gun=Objects.requireNonNull(IGun.getIGunOrNull(s));
                for(var entry:parts){
                    var item=AttachmentItemBuilder.create().setId(entry.getKey()).setCount(1).build();
                    if(gun.allowAttachment(s,item) && !gun.allowAttachmentType(s,entry.getValue().getType()))
                        matrix.add(new Case(e.getKey(),mode,false,entry.getKey()));
                }
            }
            photos.addAll(matrix);
            log("SLOT_INDEX "+matrix.size());
            return;
        }
        if(NATURAL){
            matrix.removeIf(c->!Set.of("hk_mk23","kar98").contains(c.id.getPath()));
            photos.removeIf(c->!Set.of("ak47","m4a1","ai_awp","sks_tactical").contains(c.id.getPath()));
            return;
        }
        for(var e:TimelessAPI.getAllCommonAmmoIndex()) log("AMMO "+e.getKey());
        for(var e:TimelessAPI.getAllCommonAttachmentIndex()) log("ATTACH "+e.getKey());
    }
    private static ItemStack equip(ServerPlayer p, Case c, boolean inspect){
        var data=TimelessAPI.getCommonGunIndex(c.id).orElseThrow().getGunData();
        var kit=c.shop?SHOP.get(c.id.getPath()).split(" "):null;
        var builder=GunItemBuilder.create().setId(c.id).setFireMode(c.mode).setCount(1)
            .setAmmoCount(c.shop?Integer.parseInt(kit[1]):Math.max(data.getAmmoAmount(),1))
            .setAmmoInBarrel(data.getBolt()!=Bolt.OPEN_BOLT);
        ItemStack s=builder.build(p.registryAccess());
        IGun gun=Objects.requireNonNull(IGun.getIGunOrNull(s));
        if(c.part!=null) {
            var part=AttachmentItemBuilder.create().setId(c.part).setCount(1).build();
            var type=TimelessAPI.getCommonAttachmentIndex(c.part).orElseThrow().getType();
            if(!gun.allowAttachment(s,part) || gun.allowAttachmentType(s,type)) throw new AssertionError(c);
            s=s.copy();
            gun.installAttachment(p.registryAccess(),s,part);
            s.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal(c.label()));
            log("SLOT_INSTALL "+c.id+" "+c.part+" id="+gun.getAttachmentId(s,type)+" pass="+(inspect?"server":"client"));
        }else if(c.shop){
            for(int i=2;i<kit.length;i++){
                var a=id(kit[i]);
                var info=TimelessAPI.getCommonAttachmentIndex(a);
                if(info.isEmpty()){ log("MISSING "+c.id+" "+a); missing++;continue; }
                var item=AttachmentItemBuilder.create().setId(a).setCount(1).build();
                var type=info.get().getType();
                boolean allowed=gun.allowAttachment(s,item);
                if(allowed)gun.installAttachment(p.registryAccess(),s,item);
                log("KIT "+c.id+" "+a+" allowed="+allowed+" installed="+a.equals(gun.getAttachmentId(s,type)));
            }
        } else if(inspect && c.mode==data.getFireModeSet().getFirst()){
            for(var e:TimelessAPI.getAllCommonAttachmentIndex()){
                var a=e.getKey();
                var item=AttachmentItemBuilder.create().setId(a).setCount(1).build();
                tested++;
                if(!gun.allowAttachment(s,item))continue;
                if(!gun.allowAttachmentType(s,e.getValue().getType())){
                    log("NO_SLOT "+c.id+" "+e.getKey());continue;
                }
                var copy=s.copy();
                gun.installAttachment(p.registryAccess(),copy,item);
                if(a.equals(gun.getAttachmentId(copy,e.getValue().getType()))) pairs++;
                else log("INSTALL_FAIL "+c.id+" "+a);
            }
        }
        var inv=p.getInventory();
        inv.selected=0;
        inv.setItem(0,s);
        for(int i=9;i<=12;i++)inv.setItem(i,AmmoItemBuilder.create().setId(data.getAmmoId()).setCount(64).build());
        var op=IGunOperator.fromLivingEntity(p);
        op.initialData();op.draw(()->inv.getItem(0));
        return s;
    }
    private static void exercise(ServerPlayer p,Case c) {
        var op=IGunOperator.fromLivingEntity(p);
        var d=op.getDataHolder();
        d.drawTimestamp=GunTime.nowMillis()-10_000L;
        d.shootTimestamp=-10_000L;
        d.lastShootTimestamp=-10_000L;
        op.aim(true);ads=d.isAiming;
        prev=shots;
        var charge=TimelessAPI.getCommonGunIndex(c.id).orElseThrow().getGunData().getChargeData(c.mode);
        result=op.shoot(()->-5f,()->180f,GunTime.nowMillis()-d.baseTimestamp,charge==null?0f:charge.getMaxCharge());
    }
    private static void record(ServerPlayer p,Case c) {
        var op=IGunOperator.fromLivingEntity(p);
        var d=op.getDataHolder();
        var gun=IGun.getIGunOrNull(stack);
        int delta=shots-prev;
        op.aim(false);
        String reload="INVENTORY";
        if(!gun.useInventoryAmmo(stack)){
            d.drawTimestamp=GunTime.nowMillis()-10_000;
            d.shootTimestamp=-10_000;
            d.lastShootTimestamp=-10_000;
            d.isBolting=false;
            gun.setCurrentAmmoCount(stack,0);gun.setBulletInBarrel(stack,false);
            op.reload();
            if(d.reloadStateType.isReloading()){
                var draw=new LivingEntityDrawGun(p,d);
                var action=new LivingEntityReload(p,d,draw,new LivingEntityShoot(p,d,draw));
                for(int i=0;i<10 && d.reloadStateType.isReloading();i++){
                    d.reloadTimestamp-=12_000;
                    action.tickReloadState();
                }
                reload=String.valueOf(gun.getCurrentAmmoCount(stack)+(gun.hasBulletInBarrel(stack)?1:0));
                if(!reload.equals("0"))reloads++;
            } else reload="BLOCKED";
        }
        if(result==ShootResult.SUCCESS && delta>0 && !d.gunScriptFailed) passed++;
        log("CASE "+c.id+" "+c.mode+" "+(c.shop?"SHOP":"BASE")+" shot="+result+" bullets="+delta+" aim="+ads+" reload="+reload+" scriptError="+d.gunScriptFailed);
    }
    private static void server(ServerTickEvent.Post event){
        if(!start||done||event.getServer().isDedicatedServer())return;
        var p=event.getServer().getPlayerList().getPlayerByName("SvoPackDemo");
        if(p==null)return;
        if(++ticks==1)init(p);
        if(ticks<12)return;
        if(display<0){
            if(phase==0){
                if(++row==matrix.size()){
                    if(!NATURAL)log("MATRIX passed="+passed+"/"+matrix.size()+" reloads="+reloads+" attachments="+pairs+"/"+tested+" shots="+shots);
                    display=0;phase=0;return;
                }
                Case c=matrix.get(row);log("BEGIN "+c);
                stack=equip(p,c,true);
                if(NATURAL){
                    IGun gun=IGun.getIGunOrNull(stack);
                    gun.setCurrentAmmoCount(stack,0);gun.setBulletInBarrel(stack,false);
                }else exercise(p,c);
            }
            if(NATURAL){
                phase++;
                var op=IGunOperator.fromLivingEntity(p);
                if(phase==30)op.reload();
                if((phase>34 && !op.getDataHolder().reloadStateType.isReloading())||phase>220){
                    var gun=IGun.getIGunOrNull(stack);
                    log("NATURAL "+matrix.get(row)+" ticks="+(phase-30)+" reload="+gun.getCurrentAmmoCount(stack)+" chamber="+gun.hasBulletInBarrel(stack)+" scriptError="+op.getDataHolder().gunScriptFailed);
                    phase=0;
                }
                return;
            }
            if(++phase>=5){record(p,matrix.get(row));phase=0;}
            return;
        }
        if(display==photos.size()){
            log("DONE rendered="+render.size()+" guns="+render+" bullets="+shots);
            done=true;
            return;
        }
        if(phase++==0){
            renderedFrames=0;
            equip(p,photos.get(display),false);
            prev=shots;
        }
        if(captured==display){
            if(NO_SLOT)log("SLOT_PHOTO "+photos.get(display).id+" "+photos.get(display).part+" fired="+(shots-prev)+" frames="+renderedFrames);
            log("PHOTO "+photos.get(display).id+" fired="+(shots-prev));display++;phase=0;
        }else if(phase>170) throw new AssertionError("Render timeout "+photos.get(display));
    }
    public static boolean client(Minecraft mc){
        if(done)return true;
        if(!start){
            mc.gui.getChat().clearMessages(true);
            log("CLIENT guns="+TimelessAPI.getAllClientGunIndex().size()+" ammo="+TimelessAPI.getAllClientAmmoIndex().size()+" attachments="+TimelessAPI.getAllClientAttachmentIndex().size());
            start=true;return false;
        }
        int k=display;
        if(k<0 || k>=photos.size() || k==captured)return false;
        var op=IClientPlayerGunOperator.fromLocalPlayer(mc.player);
        var s=mc.player.getMainHandItem();
        var gun=IGun.getIGunOrNull(s);
        if(gun==null||!photos.get(k).id.equals(gun.getGunId(s)))return false;
        if(NO_SLOT && !photos.get(k).matches(s)) return false;
        if(NO_SLOT && shown!=k){
            var trial=photos.get(k);
            var type=TimelessAPI.getCommonAttachmentIndex(trial.part).orElseThrow().getType();
            log("SLOT_CLIENT "+trial.id+" "+trial.part+" id="+gun.getAttachmentId(s,type));
        }
        if(shown!=k){shown=k;held=0;aimed=0;}
        held++;
        if(held==23)request=1;
        if(held==29&&!NATURAL)mc.options.keyUse.setDown(true);
        if(held>=29 && held<49 && !op.isAim())op.aim(true);
        if(held==43){request=2;aimed++;}
        if(held==46){log("CLIENT_SHOOT "+photos.get(k).id+" "+op.shoot()+" ads="+op.isAim()+" progress="+op.getClientAimingProgress(1));}
        if(held==50){mc.options.keyUse.setDown(false);op.aim(false);}
        if(held>=54 && request==0)captured=k;
        return false;
    }
    private static void render(RenderFrameEvent.Post e){
        Minecraft mc=Minecraft.getInstance();
        if(!start||mc.player==null||mc.screen!=null)return;
        var s=mc.player.getMainHandItem();
        var gun=IGun.getIGunOrNull(s);
        if(gun!=null)render.add(gun.getGunId(s).toString());
        if(NO_SLOT && gun!=null && shown>=0 && shown==display && photos.get(shown).matches(s))renderedFrames++;
        if(request==0||shown<0)return;
        String name="ta-"+(NO_SLOT ? photos.get(shown).label() : photos.get(shown).id.getPath())+(request==2?"-ads":"")+".png";
        try(var img=Screenshot.takeScreenshot(mc.getMainRenderTarget())){img.writeToFile(Path.of(name));}
        catch(Exception ex){throw new AssertionError(ex);}
        request=0;
    }
}

