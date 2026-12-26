package studio.resourcemix;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;

import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screen.*;
import net.minecraft.client.gui.screen.option.OptionsScreen;

import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.registry.Registry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.util.*;
import org.lwjgl.system.MemoryUtil;
import static org.lwjgl.glfw.GLFW.*;

import java.awt.image.DataBufferInt;
import java.nio.file.*;
import java.util.*;

public final class ResourceMix implements ClientModInitializer {
    public static boolean isBrowser(Screen s){return s instanceof Browser;}
    private static KeyBinding open;
    static int ticks;
    static void held(int hand,net.minecraft.item.ItemStack stack,boolean active){
        Usage.sample(hand,stack.isEmpty()?"":Registry.ITEM.getId(stack.getItem()).toString(),active);
    }
    public void onInitializeClient(){
        LiveFiles.recoverOnBoot(FabricLoader.getInstance().getGameDir().resolve("resourcepacks"));
        Usage.load(FabricLoader.getInstance().getConfigDir().resolve("resourcemix"));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client->{
            Usage.flush();
            try{Studio.IO.submit(()->{}).get(1200,java.util.concurrent.TimeUnit.MILLISECONDS);}catch(Exception ignored){}
        });
        open=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.resourcemix.open",InputUtil.Type.KEYSYM,GLFW_KEY_K,"key.categories.resourcemix"));
        ClientTickEvents.END_CLIENT_TICK.register(client->{
            if(++ticks%20==0&&client.currentScreen==null&&client.player!=null&&client.player.isAlive()){
                var p=client.player;
                held(0,p.getMainHandStack(),p.handSwinging||p.isUsingItem());
                held(1,p.getOffHandStack(),false);
            }
            if(Verification.pending!=null)Verification.tick(client.getOverlay()!=null,(ns,path)->{try(var r=client.getResourceManager().getResource(new Identifier(ns,path))){return r.getResourcePackName();}});
            if(LiveFiles.sweepAfter>0&&--LiveFiles.sweepAfter==0)
                LiveFiles.sweep(client.getResourcePackDir().toPath(),client.getResourcePackManager().getEnabledNames());
            if(ticks%1200==0)Usage.flush();
            while(open.wasPressed())if(client.currentScreen==null)client.openScreen(new Browser(client,null));
        });
        ScreenEvents.AFTER_INIT.register((client,screen,w,h)->{
            if(screen instanceof TitleScreen||screen instanceof OptionsScreen||screen instanceof GameMenuScreen)
                ScreenKeyboardEvents.afterKeyPress(screen).register((parent,key,scan,mods)->{
                    if(open.matchesKey(key,scan)&&client.currentScreen==parent)client.openScreen(new Browser(client,parent));
                });
        });
    }
    static final class Browser extends Screen implements Studio.Host {
        private final Screen parent;
        private final Studio m;
        private final Canvas ui;
        private final Identifier textureId=new Identifier("resourcemix","studio_canvas");
        private NativeImageBackedTexture texture;
        private final Identifier blurId=new Identifier("resourcemix","backdrop");
        private NativeImageBackedTexture backdrop;
        private boolean tried;
        // Single in-memory downsample of the paused game. Nothing is saved or transmitted.
        private void soften(net.minecraft.client.util.math.MatrixStack context){
            if(!tried){
                tried=true;
                var window=client.getWindow();
                try(var image=net.minecraft.client.util.ScreenshotUtils.takeScreenshot(window.getFramebufferWidth(),window.getFramebufferHeight(),client.getFramebuffer())){
                    int w=Math.max(1,image.getWidth()/5),h=Math.max(1,image.getHeight()/5);
                    backdrop=new NativeImageBackedTexture(w,h,false);
                    image.resizeSubRectTo(0,0,image.getWidth(),image.getHeight(),backdrop.getImage());
                    client.getTextureManager().registerTexture(blurId,backdrop);
                    backdrop.upload();backdrop.setFilter(true,false);
                }catch(RuntimeException ignored){if(backdrop!=null){backdrop.close();backdrop=null;}}
            }
            if(backdrop!=null){
                int w=backdrop.getImage().getWidth(),h=backdrop.getImage().getHeight();
                client.getTextureManager().bindTexture(blurId);
                com.mojang.blaze3d.systems.RenderSystem.color4f(1f,1f,1f,1f);
                drawTexture(context,0,0,width,height,0f,0f,w,h,w,h);
            }
        }
        private String progress="";
        private long paintTime,openedAt;
        private int panelX,panelY,panelW=1,panelH=1;
        int localX(double x){return ui.lx((x-panelX)/panelW);}
        int localY(double y){return ui.ly((y-panelY)/panelH);}
        Browser(MinecraftClient client,Screen parent){
            super(new net.minecraft.text.LiteralText("Resource Mix"));
            this.parent=parent;
            m=new Studio(new Storage(FabricLoader.getInstance().getConfigDir().resolve("resourcemix"),client.getResourcePackDir().toPath()),this);
            ui=new Canvas(m);Usage.flush();
        }
        @Override public String bindingLabel(){return open.isUnbound()?"—":open.getBoundKeyLocalizedText().getString();}
        @Override public void resetBinding(){assign(open.getDefaultKey());}
        private void assign(InputUtil.Key key){
            for(var other:client.options.keysAll){
                if(other!=open&&!other.isUnbound()&&other.getBoundKeyTranslationKey().equals(key.getTranslationKey())){
                    m.toast("Клавиша занята. Выбери другую или измени её в управлении.",true);return;
                }
            }
            open.setBoundKey(key);KeyBinding.updateKeysByCode();client.options.write();
            m.popup("");m.toast("Открыть Resource Mix   •   "+bindingLabel(),false);
        }
        @Override public String local(Catalog.Item it){
            if(it.group!=2&&it.group!=3)return null;
            String namespace=it.path.split("/",3)[1];
            String key=(it.group==2?"item.":"block.")+namespace+"."+it.id;
            return I18n.hasTranslation(key)?I18n.translate(key):null;
        }
        @Override public void leave(){onClose();}
        @Override public void onClose(){if(m.busy.isEmpty())client.openScreen(parent);}
        @Override public void folder(Path p){Util.getOperatingSystem().open(p.toFile());}
        @Override public String clipboard(){return client.keyboard.getClipboard();}
        @Override public void clipboard(String s){client.keyboard.setClipboard(s);}
        @Override public Path origin(){
            var paths=FabricLoader.getInstance().getModContainer("resourcemix").orElseThrow().getOrigin().getPaths();
            return paths.size()==1?paths.get(0):null;
        }
        @Override public boolean active(){
            for(String id:client.getResourcePackManager().getEnabledNames())
                if(id.equals(LiveFiles.ID)||id.startsWith("file/")&&LiveFiles.OLD.matcher(id.substring(5)).matches())return true;
            return false;
        }
        @Override public boolean currentPack(){return LiveFiles.current(m.store.packs,client.getResourcePackManager().getEnabledNames());}
        @Override public void activate(Path built){
            var manager=client.getResourcePackManager();
            var ids=new ArrayList<>(manager.getEnabledNames());
            var before=List.copyOf(ids);
            ids.removeIf(id->LiveFiles.member(m.store.packs,id));
            if(built!=null)ids.add(LiveFiles.ID);
            LiveFiles.sweepAfter=160;
            if(before.equals(ids)||built!=null&&currentPack()){
                if(built!=null)client.reloadResources();
                return;
            }
            manager.scanPacks();
            if(built!=null&&!manager.hasProfile(LiveFiles.ID))throw new IllegalStateException("Minecraft не распознал рабочую папку");
            manager.setEnabledProfiles(ids);
            client.options.resourcePacks.removeIf(id->LiveFiles.member(m.store.packs,id));
            if(built!=null)client.options.resourcePacks.add(LiveFiles.ID);
            client.options.write();client.reloadResources();
        }
        @Override public void filesDragged(List<Path> files){m.scan(List.copyOf(files));}
        @Override protected void init(){m.dirty=true;}
        @Override public void tick(){m.tick();}
        @Override public void removed(){
            m.cleanup();
            if(backdrop!=null){client.getTextureManager().destroyTexture(blurId);backdrop=null;}
            if(texture!=null){client.getTextureManager().destroyTexture(textureId);texture=null;}
            super.removed();
        }
        @Override public void render(net.minecraft.client.util.math.MatrixStack context,int mx,int my,float delta){
            if(client.world==null)renderBackground(context);
            else {soften(context);fill(context,0,0,width,height,0x3510192a);}
            var window=client.getWindow();
            int pixelW=Math.max(1,window.getFramebufferWidth()),pixelH=Math.max(1,window.getFramebufferHeight());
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
            if(texture==null||texture.getImage()==null||texture.getImage().getWidth()!=w||texture.getImage().getHeight()!=h){
                texture=new NativeImageBackedTexture(w,h,false);
                client.getTextureManager().registerTexture(textureId,texture);
                m.dirty=true;paintTime=0;
            }
            if(ui.surface!=null)ui.move(localX(mx),localY(my));
            long now=System.nanoTime();
            if(!progress.equals(m.progress)&&now-paintTime>100_000_000L){progress=m.progress;m.dirty=true;}
            if(m.dirty&&(paintTime==0||now-paintTime>16_000_000L)){
                ui.paint(w,h);paintTime=now;
                int[] argb=((DataBufferInt)ui.surface.getRaster().getDataBuffer()).getData();
                var img=texture.getImage();
                for(int y=0,i=0;y<h;y++)for(int x=0;x<w;x++){
                    int c=argb[i++];
                    img.setPixelColor(x,y,(c&0xff00ff00)|((c&255)<<16)|((c>>>16)&255));
                }
                texture.upload();
            }
            client.getTextureManager().bindTexture(textureId);
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
            com.mojang.blaze3d.systems.RenderSystem.color4f(1f,1f,1f,1f);
            drawTexture(context,panelX,panelY,panelW,panelH,0f,0f,w,h,w,h);
            com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        }
        @Override public boolean mouseClicked(double x,double y,int button){
            if(ui.surface!=null)ui.click(localX(x),localY(y),button);
            return true;
        }
        @Override public boolean mouseReleased(double x,double y,int button){ui.dragging=null;return true;}
        @Override public boolean mouseScrolled(double x,double y,double vertical){
            if(ui.surface!=null&&vertical!=0)ui.wheel(localX(x),localY(y),(int)(-Math.signum(vertical)*Math.max(1,Math.min(4,Math.abs(vertical)))));
            return true;
        }
        private boolean slash;
        @Override public boolean charTyped(char ch,int modifiers){
            if(!m.busy.isEmpty())return true;
            if(slash){slash=false;if(ch=='/')return true;}
            if(!Character.isISOControl(ch)&&(modifiers&(GLFW_MOD_CONTROL|GLFW_MOD_SUPER))==0)m.type(String.valueOf(ch));
            return true;
        }
        @Override public boolean keyPressed(int k,int scan,int modifiers){
            boolean ctrl=(modifiers&(GLFW_MOD_CONTROL|GLFW_MOD_SUPER))!=0;
            slash=false;
            if(!m.busy.isEmpty())return true;
            m.dirty=true;
            if(k==GLFW_KEY_ESCAPE){m.escape();return true;}
            if(m.modal.equals("binding")){assign(InputUtil.fromKeyCode(k,scan));return true;}
            if(!m.modal.isEmpty()&&!m.modal.equals("presets"))return true;
            if(ctrl&&k==GLFW_KEY_F&&m.modal.isEmpty()){m.focus=m.choosing?"baseSearch":"q";m.selectAll=true;return true;}
            if(k==GLFW_KEY_TAB&&m.modal.isEmpty()){m.focus=m.choosing?"baseSearch":m.focus.equals("q")?"pack":"q";m.selectAll=true;return true;}
            if(k==GLFW_KEY_F5&&m.modal.isEmpty()){m.scan(List.of());return true;}
            if(k==GLFW_KEY_SLASH&&m.focus.isEmpty()&&m.modal.isEmpty()){m.focus=m.choosing?"baseSearch":"q";slash=true;return true;}
            if(!m.focus.isEmpty()){
                if(ctrl&&k==GLFW_KEY_A)m.selectAll=true;
                if(ctrl&&k==GLFW_KEY_V)m.type(clipboard());
                if(ctrl&&(k==GLFW_KEY_C||k==GLFW_KEY_X)){clipboard(m.field());if(k==GLFW_KEY_X)m.change("");}
                if(k==GLFW_KEY_BACKSPACE)m.backspace(ctrl);
                if(k==GLFW_KEY_DELETE)m.change("");
                if(k==GLFW_KEY_ENTER||k==GLFW_KEY_KP_ENTER){
                    if(m.focus.equals("baseSearch")){
                        if(!m.packList.isEmpty())m.setBase(m.packList.get(0));
                    }else if(m.focus.equals("preset"))m.savePreset();
                    else{if(m.focus.equals("q")&&!m.items.isEmpty())m.item(m.items.get(0));m.focus="";m.selectAll=false;}
                }
                if(k!=GLFW_KEY_DOWN&&k!=GLFW_KEY_UP)return true;
            }
            if(!m.modal.isEmpty()||m.choosing)return true;
            if(ctrl&&k==GLFW_KEY_Z)m.undo();
            if(ctrl&&k==GLFW_KEY_S)m.popup("presets");
            if(ctrl&&k==GLFW_KEY_ENTER)m.output(true);
            if(!m.items.isEmpty()&&(k==GLFW_KEY_UP||k==GLFW_KEY_DOWN)){
                int i=Catalog.limit(m.items.indexOf(m.current)+(k==GLFW_KEY_DOWN?1:-1),0,m.items.size()-1);
                m.item(m.items.get(i));m.is=Catalog.limit(m.is,Math.max(0,i-Math.max(1,ui.visibleItems)+1),i);
            }
            if(!m.options.isEmpty()){
                if(k==GLFW_KEY_LEFT||k==GLFW_KEY_RIGHT){
                    int j=Math.floorMod(m.options.indexOf(m.show())+(k==GLFW_KEY_RIGHT?1:-1),m.options.size());
                    m.hover=null;m.pointed=m.options.get(j);
                    if(j<m.vs||j>=m.vs+ui.cols*ui.rows)m.vs=j;
                }
                if(k==GLFW_KEY_SPACE&&m.show()!=null)m.pin(m.show());
                if(!ctrl&&(k==GLFW_KEY_ENTER||k==GLFW_KEY_KP_ENTER))m.pick(m.show());
            }
            return true;
        }
    }
}
