package studio.resourcemix;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.input.*;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;
import static com.mojang.blaze3d.platform.InputConstants.*;

import java.awt.image.DataBufferInt;
import java.nio.file.*;
import java.util.*;

public final class ResourceMix implements ClientModInitializer {
    public static boolean isBrowser(Screen s){return s instanceof Browser;}
    private static KeyMapping open;
    static int ticks;
    static void held(int hand,net.minecraft.world.item.ItemStack stack,boolean active){
        Usage.sample(hand,stack.isEmpty()?"":BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),active);
    }
    public void onInitializeClient(){
        LiveFiles.recoverOnBoot(FabricLoader.getInstance().getGameDir().resolve("resourcepacks"));
        Usage.load(FabricLoader.getInstance().getConfigDir().resolve("resourcemix"));
        ClientLifecycleEvents.CLIENT_STOPPING.register(minecraft->{
            Usage.flush();
            try{Studio.IO.submit(()->{}).get(1200,java.util.concurrent.TimeUnit.MILLISECONDS);}catch(Exception ignored){}
        });
        open=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.resourcemix.open",KEY_K,KeyMapping.Category.register(Identifier.fromNamespaceAndPath("resourcemix","main"))));
        ClientTickEvents.END_CLIENT_TICK.register(minecraft->{
            if(++ticks%20==0&&minecraft.gui.screen()==null&&minecraft.player!=null&&minecraft.player.isAlive()){
                var p=minecraft.player;
                held(0,p.getMainHandItem(),minecraft.options.keyAttack.isDown()||p.isUsingItem());
                held(1,p.getOffhandItem(),false);
            }
            if(Verification.pending!=null)Verification.tick(minecraft.gui.overlay()!=null,(ns,path)->minecraft.getResourceManager().getResource(Identifier.fromNamespaceAndPath(ns,path)).orElseThrow().sourcePackId());
            if(LiveFiles.sweepAfter>0&&--LiveFiles.sweepAfter==0)
                LiveFiles.sweep(minecraft.getResourcePackDirectory(),minecraft.getResourcePackRepository().getSelectedIds());
            if(ticks%1200==0)Usage.flush();
            while(open.consumeClick())if(minecraft.gui.screen()==null)minecraft.gui.setScreen(new Browser(minecraft,null));
        });
        ScreenEvents.AFTER_INIT.register((minecraft,screen,w,h)->{
            if(screen instanceof TitleScreen||screen instanceof OptionsScreen||screen instanceof PauseScreen)
                ScreenKeyboardEvents.afterKeyPress(screen).register((parent,key)->{
                    if(open.matches(key)&&minecraft.gui.screen()==parent)minecraft.gui.setScreen(new Browser(minecraft,parent));
                });
        });
    }
    static final class Browser extends Screen implements Studio.Host {
        private final Screen parent;
        private final Studio m;
        private final Canvas ui;
        private final Identifier textureId=Identifier.fromNamespaceAndPath("resourcemix","studio_canvas");
        private DynamicTexture texture;
        private String progress="";
        private long paintTime,openedAt;
        private int panelX,panelY,panelW=1,panelH=1;
        int localX(double x){return ui.lx((x-panelX)/panelW);}
        int localY(double y){return ui.ly((y-panelY)/panelH);}
        Browser(Minecraft minecraft,Screen parent){
            super(Component.literal("Resource Mix"));
            this.parent=parent;
            m=new Studio(new Storage(FabricLoader.getInstance().getConfigDir().resolve("resourcemix"),minecraft.getResourcePackDirectory()),this);
            ui=new Canvas(m);Usage.flush();
        }
        @Override public String bindingLabel(){return open.isUnbound()?"—":open.getTranslatedKeyMessage().getString();}
        @Override public void resetBinding(){assign(open.getDefaultKey());}
        private void assign(com.mojang.blaze3d.platform.InputConstants.Key key){
            for(var other:minecraft.options.keyMappings){
                if(other!=open&&!other.isUnbound()&&other.matches(key)){
                    m.toast("Клавиша занята. Выбери другую или измени её в управлении.",true);return;
                }
            }
            open.setKey(key);KeyMapping.resetMapping();minecraft.options.save();
            m.popup("");m.toast("Открыть Resource Mix   •   "+bindingLabel(),false);
        }
        @Override public String local(Catalog.Item it){
            if(it.group!=2&&it.group!=3)return null;
            String namespace=it.path.split("/",3)[1];
            String key=(it.group==2?"item.":"block.")+namespace+"."+it.id;
            return key.equals(I18n.get(key))?null:I18n.get(key);
        }
        @Override public void leave(){onClose();}
        @Override public void onClose(){if(m.busy.isEmpty())minecraft.gui.setScreen(parent);}
        @Override public void folder(Path p){org.lwjgl.sdl.SDLMisc.SDL_OpenURL(p.toUri().toASCIIString());}
        @Override public String clipboard(){return minecraft.keyboardHandler.getClipboard();}
        @Override public void clipboard(String s){minecraft.keyboardHandler.setClipboard(s);}
        @Override public Path origin(){
            var paths=FabricLoader.getInstance().getModContainer("resourcemix").orElseThrow().getOrigin().getPaths();
            return paths.size()==1?paths.get(0):null;
        }
        @Override public boolean active(){
            for(String id:minecraft.getResourcePackRepository().getSelectedIds())
                if(id.equals(LiveFiles.ID)||id.startsWith("file/")&&LiveFiles.OLD.matcher(id.substring(5)).matches())return true;
            return false;
        }
        @Override public boolean currentPack(){return LiveFiles.current(m.store.packs,minecraft.getResourcePackRepository().getSelectedIds());}
        @Override public void activate(Path built){
            var manager=minecraft.getResourcePackRepository();
            var ids=new ArrayList<>(manager.getSelectedIds());
            var before=List.copyOf(ids);
            ids.removeIf(id->LiveFiles.member(m.store.packs,id));
            if(built!=null)ids.add(LiveFiles.ID);
            LiveFiles.sweepAfter=160;
            if(before.equals(ids)||built!=null&&currentPack()){
                if(built!=null)minecraft.reloadResourcePacks();
                return;
            }
            manager.reload();
            if(built!=null&&!manager.isAvailable(LiveFiles.ID))throw new IllegalStateException("Minecraft не распознал рабочую папку");
            manager.setSelected(ids);
            minecraft.options.updateResourcePacks(manager);
        }
        @Override public void onFilesDrop(List<Path> files){m.scan(List.copyOf(files));}
        @Override protected void init(){m.dirty=true;}
        @Override public boolean isPauseScreen(){return true;}
        @Override public void extractBackground(GuiGraphicsExtractor context,int x,int y,float delta){
            if(minecraft.level==null)extractPanorama(context,delta);
            extractBlurredBackground(context);
            context.fill(0,0,width,height,0x3510192a);
        }
        @Override public void tick(){m.tick();}
        @Override public void removed(){
            m.cleanup();
            if(texture!=null){minecraft.getTextureManager().release(textureId);texture=null;}
            super.removed();
        }
        @Override public void extractRenderState(GuiGraphicsExtractor context,int mx,int my,float delta){
            var window=minecraft.getWindow();
            int pixelW=Math.max(1,window.getWidth()),pixelH=Math.max(1,window.getHeight());
            double fit=Math.min(pixelW/1140.0,pixelH/704.0);
            double ratio=switch(m.state.scale){case 0->.60;case 2->.85;default->.70;};
            if(pixelW<1050||pixelH<630)ratio=Math.min(.94,ratio+.12);
            double factor=Math.min(1.8,fit*ratio);
            int w=Math.max(1,(int)Math.round(1140*factor)),h=Math.max(1,(int)Math.round(704*factor));
            if(openedAt==0)openedAt=System.nanoTime();
            double t=Math.min(1,(System.nanoTime()-openedAt)/160000000.);
            double ease=1-.085*Math.pow(1-t,3);
            panelW=Math.max(1,(int)Math.round(w*ease*width/pixelW));
            panelH=Math.max(1,(int)Math.round(h*ease*height/pixelH));
            panelX=(width-panelW)/2;panelY=(height-panelH)/2;
            if(texture==null||texture.getPixels()==null||texture.getPixels().getWidth()!=w||texture.getPixels().getHeight()!=h){
                texture=new DynamicTexture("Resource Mix",w,h,false);
                minecraft.getTextureManager().register(textureId,texture);
                m.dirty=true;paintTime=0;
            }
            if(ui.surface!=null)ui.move(localX(minecraft.mouseHandler.getScaledXPos(window)),localY(minecraft.mouseHandler.getScaledYPos(window)));
            long now=System.nanoTime();
            if(!progress.equals(m.progress)&&now-paintTime>100_000_000L){progress=m.progress;m.dirty=true;}
            if(m.dirty&&(paintTime==0||now-paintTime>16_000_000L)){
                ui.paint(w,h);paintTime=now;
                int[] argb=((DataBufferInt)ui.surface.getRaster().getDataBuffer()).getData();
                for(int i=0;i<argb.length;i++){
                    int v=argb[i];argb[i]=(v&0xff00ff00)|((v&255)<<16)|((v>>>16)&255);
                }
                MemoryUtil.memIntBuffer(texture.getPixels().getPointer(),argb.length).put(argb);
                texture.upload();
            }
            context.blit(RenderPipelines.GUI_TEXTURED,textureId,panelX,panelY,0,0,panelW,panelH,w,h,w,h);
        }
        @Override public boolean mouseClicked(MouseButtonEvent click,boolean twice){
            if(ui.surface!=null)ui.click(localX(click.x()),localY(click.y()),click.button()==MOUSE_BUTTON_LEFT?0:click.button()==MOUSE_BUTTON_RIGHT?1:-1);
            return true;
        }
        @Override public boolean mouseReleased(MouseButtonEvent click){ui.dragging=null;return true;}
        @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
            if(ui.surface!=null&&vertical!=0)ui.wheel(localX(x),localY(y),(int)(-Math.signum(vertical)*Math.max(1,Math.min(4,Math.abs(vertical)))));
            return true;
        }
        private boolean slash;
        @Override public boolean charTyped(CharacterEvent e){
            if(!m.busy.isEmpty())return true;
            if(slash){slash=false;if(e.codepoint()=='/')return true;}
            if(e.isAllowedChatCharacter())m.type(e.codepointAsString());
            return true;
        }
        @Override public boolean keyPressed(KeyEvent e){
            int k=e.key();
            boolean ctrl=e.hasControlDownWithQuirk();
            slash=false;
            if(!m.busy.isEmpty())return true;
            m.dirty=true;
            if(k==KEY_ESCAPE){m.escape();return true;}
            if(m.modal.equals("binding")){assign(getKey(e));return true;}
            if(!m.modal.isEmpty()&&!m.modal.equals("presets"))return true;
            if(ctrl&&k==KEY_F&&m.modal.isEmpty()){m.focus=m.choosing?"baseSearch":"q";m.selectAll=true;return true;}
            if(k==KEY_TAB&&m.modal.isEmpty()){m.focus=m.choosing?"baseSearch":m.focus.equals("q")?"pack":"q";m.selectAll=true;return true;}
            if(k==KEY_F5&&m.modal.isEmpty()){m.scan(List.of());return true;}
            if(k==KEY_SLASH&&m.focus.isEmpty()&&m.modal.isEmpty()){m.focus=m.choosing?"baseSearch":"q";slash=true;return true;}
            if(!m.focus.isEmpty()){
                if(ctrl&&k==KEY_A)m.selectAll=true;
                if(ctrl&&k==KEY_V)m.type(clipboard());
                if(ctrl&&(k==KEY_C||k==KEY_X)){clipboard(m.field());if(k==KEY_X)m.change("");}
                if(k==KEY_BACKSPACE)m.backspace(ctrl);
                if(k==KEY_DELETE)m.change("");
                if(k==KEY_RETURN||k==KEY_NUMPADENTER){
                    if(m.focus.equals("baseSearch")){
                        if(!m.packList.isEmpty())m.setBase(m.packList.get(0));
                    }else if(m.focus.equals("preset"))m.savePreset();
                    else{if(m.focus.equals("q")&&!m.items.isEmpty())m.item(m.items.get(0));m.focus="";m.selectAll=false;}
                }
                if(k!=KEY_DOWN&&k!=KEY_UP)return true;
            }
            if(!m.modal.isEmpty()||m.choosing)return true;
            if(ctrl&&k==KEY_Z)m.undo();
            if(ctrl&&k==KEY_S)m.popup("presets");
            if(ctrl&&k==KEY_RETURN)m.output(true);
            if(!m.items.isEmpty()&&(k==KEY_UP||k==KEY_DOWN)){
                int i=Catalog.limit(m.items.indexOf(m.current)+(k==KEY_DOWN?1:-1),0,m.items.size()-1);
                m.item(m.items.get(i));m.is=Catalog.limit(m.is,Math.max(0,i-Math.max(1,ui.visibleItems)+1),i);
            }
            if(!m.options.isEmpty()){
                if(k==KEY_LEFT||k==KEY_RIGHT){
                    int j=Math.floorMod(m.options.indexOf(m.show())+(k==KEY_RIGHT?1:-1),m.options.size());
                    m.hover=null;m.pointed=m.options.get(j);
                    if(j<m.vs||j>=m.vs+ui.cols*ui.rows)m.vs=j;
                }
                if(k==KEY_SPACE&&m.show()!=null)m.pin(m.show());
                if(!ctrl&&(k==KEY_RETURN||k==KEY_NUMPADENTER))m.pick(m.show());
            }
            return true;
        }
    }
}
