package studio.resourcemix;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import java.util.zip.ZipFile;
import static studio.resourcemix.Catalog.*;

final class Studio {
    interface Host {
        void leave();
        void folder(Path p);
        void clipboard(String s);
        String clipboard();
        void activate(Path file);
        boolean active();
        default boolean currentPack(){return false;}
        default String bindingLabel(){return "K";}
        default void resetBinding(){}
        default Path origin(){return null;}
        String local(Item it);
    }
    static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"Resource Mix / files");t.setDaemon(true);return t;});
    static final ExecutorService IMAGES=Executors.newFixedThreadPool(2,r->{Thread t=new Thread(r,"Resource Mix / previews");t.setDaemon(true);return t;});
    static Catalog cache;
    static Storage.State last;
    final Storage store;
    final Host host;
    Storage.State state;
    Catalog catalog;
    final Queue<Runnable> mailbox=new ConcurrentLinkedQueue<>();
    final Set<Skin> pending=new HashSet<>();
    final Map<Skin,Thumb> previews=new LinkedHashMap<>(128,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<Skin,Thumb> e){return size()>192;}
    };
    final Deque<LinkedHashMap<String,String>> history=new ArrayDeque<>();
    final ArrayList<Item> items=new ArrayList<>();
    final ArrayList<Skin> options=new ArrayList<>();
    boolean dirty=true,onlyStars=false,onlyItems=false,hand=false,selectAll=false;
    volatile boolean disposed=false;
    String baseQuery="",q="",pack="",preset="",modal="",focus="",message="",busy="";
    volatile String progress="";
    long expire=0,saveAt=0;
    boolean warning;
    int group=0,is=0,vs=0,cs=0,ps=0;
    Item current;
    Skin hover,pointed;
    int numStars,baseScroll;
    boolean choosing;
    static final List<String> ORDER=List.of("Для меня","По числу паков","По алфавиту");
    final ArrayList<String> packList=new ArrayList<>();
    void bases(){
        packList.clear();
        if(catalog==null)return;
        String[] words=norm(baseQuery).split("\\s+"),alt=Arrays.stream(words).map(Studio::layout).toArray(String[]::new);
        if(state.baseChosen&&(baseQuery.isBlank()||matches("как в игре текущий вид без основы",words,alt)))packList.add("");
        for(var entry:catalog.bases.entrySet()){
            var p=entry.getValue();
            if(p.sample()&&hideSamples()&&!entry.getKey().equals(state.base))continue;
            if(matches(norm(p.source.label()),words,alt))packList.add(entry.getKey());
        }
        packList.sort(Comparator.comparing((String id)->!id.equals(state.base)).thenComparing(id->!id.isEmpty())
            .thenComparing(id->!id.isEmpty()&&catalog.bases.get(id).sample()));
        baseScroll=0;dirty=true;
    }
    void openBases(){
        choosing=true;focus=modal=baseQuery="";hover=pointed=null;bases();
    }
    void setBase(String id){
        if(!id.isEmpty()&&!catalog.bases.containsKey(id))return;
        if(!id.equals(state.base))snapshot();
        state.base=id;state.baseChosen=true;choosing=false;focus=modal=baseQuery="";
        if(id.startsWith("demo/"))state.hideSamples=false;
        pack="";
        if(!id.isEmpty()&&!state.selected.containsKey(state.current)&&(current==null||current.find(id)==null)){
            var cover=catalog.bases.get(id).cover;
            if(!cover.isEmpty()){current=catalog.items.get(cover.get(0).path());state.current=current.path;}
        }
        refresh(true);saveSoon();
    }
    String baseName(){
        if(state.base.isEmpty())return "Как в игре";
        var b=catalog.bases.get(state.base);
        return b==null?"Пак недоступен":b.source.label();
    }
    boolean missingBase(){return !state.base.isEmpty()&&!catalog.bases.containsKey(state.base);}
    boolean empty(){return state.selected.isEmpty()&&state.base.isEmpty();}
    LinkedHashMap<String,String> mix(){
        var recipe=new LinkedHashMap<>(state.selected);
        if(!state.base.isEmpty())recipe.put("@base",state.base);
        return recipe;
    }
    void restore(Map<String,String> recipe){
        var manual=new LinkedHashMap<>(recipe);
        state.base=catalog.equivalent(manual.remove("@base"));
        if(state.base.startsWith("demo/"))state.hideSamples=false;
        manual.replaceAll((path,id)->catalog.equivalent(id));
        state.selected=manual;state.baseChosen=true;choosing=false;cs=0;
        refresh(false);saveSoon();
    }
    Skin inherited(Item i){return i==null?null:i.find(state.base);}
    Skin effective(Item i){return choice(i)!=null?choice(i):inherited(i);}
    void mark(Skin skin){
        for(String token:List.of(skin.token(),skin.path()))state.used.compute(token,(key,n)->n==null?1:Math.min(5000,n+1));
        while(state.used.size()>10000)state.used.remove(state.used.keySet().iterator().next());
    }
    void authorTap(){
        long now=System.currentTimeMillis();if(now-lastTap>1700)taps=0;
        lastTap=now;if(++taps>=5){taps=0;popup("author");}
    }
    long lastTap;int taps;
    Studio(Storage store,Host host){
        this.store=store;this.host=host;
        state=last;
        if(state==null){
            try{state=store.load();}catch(Exception e){state=new Storage.State();toast(e.getMessage(),true);}
            last=state;
        }
        if(cache==null)scan(List.of());else install(cache);
    }
    void install(Catalog c){
        cache=catalog=c;previews.clear();pending.clear();
        for(Item i:c.items.values()){
            String name=host.local(i);
            if(name!=null&&!name.isBlank()){i.name=name;i.index();}
        }
        current=c.items.get(state.current);
        if(c.external>0&&state.selected.isEmpty()&&state.stars.isEmpty()&&current!=null&&current.skins.values().stream().allMatch(s->s.sample()))current=null;
        state.base=c.equivalent(state.base);cs=0;
        if(!state.baseChosen||missingBase())choosing=true;
        refresh(true);bases();dirty=true;
    }
    void scan(List<Path> files){
        if(!busy.isEmpty())return;
        var saved=new LinkedHashMap<>(state.selected);
        modal="";focus="";progress="";busy="Обновляем каталог";dirty=true;
        IO.submit(()->{
            try{
                if(!files.isEmpty())store.copyPacks(files);
                var result=Catalog.scan(store.library,store.packs,s->progress=s);
                MixPlan.checkSaved(result,saved);
                Files.write(store.dir.resolve("scan.log"),result.warnings);
                mailbox.add(()->{
                    busy="";progress="";install(result);
                    int missing=missingCount();
                    if(missing>0)toast("Недоступных замен • "+missing+"    Остальные можно применить",true);
                    else if(!result.warnings.isEmpty())toast("При чтении пропущено • "+result.warnings.size()+"   Подробности в «Мои паки»",true);
                    else if(result.external>0)toast("Готово   •   Пользовательских паков "+result.external,false);
                });
            }catch(Exception e){failed(e);}
        });
    }
    void failed(Exception e){
        mailbox.add(()->{busy="";progress="";toast(e.getMessage()==null?"Ошибка при чтении файлов":e.getMessage(),true);});
    }
    void toast(String msg,boolean bad){message=msg==null?"Ошибка":msg;expire=System.currentTimeMillis()+(bad?5500:2800);warning=bad;dirty=true;}
    void saveSoon(){saveAt=System.currentTimeMillis()+250;dirty=true;}
    void save(){
        saveAt=0;
        String snapshot=Storage.JSON.toJson(state);
        IO.submit(()->{try{store.save(snapshot);}catch(Exception e){failed(e);}});
    }
    void cleanup(){disposed=true;if(saveAt!=0)save();previews.clear();}
    void tick(){
        for(Runnable r;(r=mailbox.poll())!=null;)r.run();
        long now=System.currentTimeMillis();
        if(expire>0&&expire<now){message="";expire=0;dirty=true;}
        if(saveAt>0&&now>=saveAt)save();
    }
    Thumb preview(Skin s){
        if(s==null)return null;
        if(previews.containsKey(s))return previews.get(s);
        if(pending.size()<72&&pending.add(s)){
            Catalog snapshot=catalog;
            IMAGES.submit(()->{
                if(disposed)return;
                Thumb thumb=null;
                try(ZipFile zip=s.src().zip()){thumb=Catalog.preview(snapshot,s,zip);}
                catch(Exception ignored){}
                Thumb result=thumb;
                mailbox.add(()->{
                    if(catalog==snapshot){pending.remove(s);previews.put(s,result);dirty=true;}
                });
            });
        }
        return null;
    }
    static String layout(String s){
        String en="qwertyuiop[]asdfghjkl;'zxcvbnm,.",ru="йцукенгшщзхъфывапролджэячсмитьбю";
        StringBuilder out=new StringBuilder();
        for(char ch:s.toCharArray()){
            int k=en.indexOf(ch),j=ru.indexOf(ch);out.append(k>=0?ru.charAt(k):j>=0?en.charAt(j):ch);
        }
        return out.toString();
    }
    static boolean matches(String corpus,String[] words,String[] alt){
        for(int i=0;i<words.length;i++)if(!corpus.contains(words[i])&&!corpus.contains(alt[i]))return false;
        return true;
    }
    boolean star(Skin s){return s!=null&&state.stars.contains(s.token());}
    boolean hideSamples(){return catalog!=null&&catalog.external>0&&state.hideSamples;}
    boolean starred(Item i){return favoritePaths.contains(i.path);}
    final HashSet<String> favoritePaths=new HashSet<>();
    Skin choice(Item i){return i==null?null:catalog.available(i.path,state.selected.get(i.path));}
    boolean unavailable(Map.Entry<String,String> e){return catalog.available(e.getKey(),e.getValue())==null;}
    int missingCount(){
        int count=0;
        for(var e:state.selected.entrySet())if(unavailable(e))count++;
        return count;
    }
    void removeUnavailable(){
        if(!busy.isEmpty())return;
        int n=missingCount();
        if(n==0)return;
        snapshot();
        state.selected.entrySet().removeIf(this::unavailable);
        cs=0;refresh(false);saveSoon();
        toast("Убрано замен • "+n+"    Отменить — Ctrl+Z",false);
    }
    Skin cover(Item i){
        var s=effective(i);
        if(s!=null&&(!hideSamples()||!s.sample()))return s;
        if(starred(i))for(Skin k:i.skins.values())if(star(k)&&(!hideSamples()||!k.sample()))return k;
        return i.skins.values().iterator().next();
    }
    Skin show(){return hover!=null?hover:pointed!=null?pointed:effective(current)!=null&&options.contains(effective(current))?effective(current):options.isEmpty()?null:options.get(0);}
    void refresh(boolean ensure){
        if(catalog==null)return;
        favoritePaths.clear();
        for(String t:state.stars){int j=t.indexOf('|');if(j>0&&(!hideSamples()||!t.substring(j+1).startsWith("demo/"))&&catalog.lookup(t.substring(0,j),t.substring(j+1))!=null)favoritePaths.add(t.substring(0,j));}
        items.clear();
        String key=norm(q).replace("minecraft:","").replace("мечи","меч").replace("перлы","перл").replace("тотемы","тотем").replace("swords","sword");String[] words=key.split("\\s+"),alt=Arrays.stream(words).map(Studio::layout).toArray(String[]::new);
        for(Item i:catalog.items.values())if((!hideSamples()||i.external)&&(!onlyItems||starred(i))&&i.match(group)&&matches(i.search,words,alt))items.add(i);
        Comparator<Item> sort=Comparator.comparing((Item i)->!starred(i));
        if(state.sort==0){
            for(Item i:items)i.score=Usage.weight(i,state);
            sort=sort.thenComparingDouble(i->-i.score).thenComparingInt(i->i.rank);
        }else if(state.sort==1)sort=sort.thenComparingInt((Item i)->-i.coverage).thenComparingInt(i->i.rank);
        items.sort(sort.thenComparing(i->i.name,String.CASE_INSENSITIVE_ORDER).thenComparing(i->i.path));
        if(!items.contains(current))current=items.isEmpty()?null:items.get(0);
        if(current!=null&&!current.external&&q.isBlank()&&group==0&&catalog.external>0&&state.selected.isEmpty()&&state.stars.isEmpty()&&items.stream().anyMatch(i->i.external))current=items.stream().filter(i->i.external).findFirst().orElse(current);
        if(ensure)is=vs=0;
        variants();
    }
    void variants(){
        hover=pointed=null;options.clear();numStars=0;dirty=true;
        if(current==null)return;
        Item subject=current;Catalog source=catalog;
        if(subject.hidden==null&&subject.external&&!subject.checking){
            subject.checking=true;
            IMAGES.submit(()->{
                try{
                    if(disposed)return;
                    subject.hidden=subject.duplicates(source);
                    mailbox.add(()->{if(source==catalog&&subject==current&&!subject.hidden.isEmpty())variants();});
                }finally{subject.checking=false;}
            });
        }
        String[] words=norm(pack).split("\\s+"),alt=Arrays.stream(words).map(Studio::layout).toArray(String[]::new);
        for(Skin s:current.skins.values()){
            if(hideSamples()&&s.sample())continue;
            if(pack.isBlank()&&current.hidden!=null&&current.hidden.contains(s)&&!star(s)&&!s.equals(effective(current))&&!s.equals(inherited(current)))continue;
            if(star(s))numStars++;
            if((!onlyStars||star(s))&&matches(norm(s.label()),words,alt))options.add(s);
        }
        Comparator<Skin> order=Comparator.comparing((Skin s)->!star(s));
        if(state.sort==0)order=order.thenComparingInt(s->-state.used.getOrDefault(s.token(),0));
        if(state.sort!=2)order=order.thenComparingInt(s->-current.copies(s)).thenComparing(Skin::sample);
        else order=order.thenComparing(Skin::label,String.CASE_INSENSITIVE_ORDER);
        options.sort(order);
        if(vs==0&&state.sort==0&&effective(current)!=null&&options.remove(effective(current))){
            var selected=effective(current);
            options.add(star(selected)?0:Math.min(numStars,options.size()),selected);
        }
    }
    void pin(Skin skin){
        if(!state.stars.remove(skin.token())){state.stars.add(skin.token());vs=is=0;}
        refresh(false);saveSoon();
    }
    void item(Item it){current=it;state.current=it.path;vs=0;variants();saveSoon();}
    void jump(String path){
        Item target=catalog.items.get(path);
        if(target==null){toast("Добавьте исходный пак или нажмите крестик",true);return;}
        if(choice(target)!=null&&choice(target).sample()&&hideSamples()){state.hideSamples=false;saveSoon();}
        q=pack="";onlyItems=onlyStars=false;group=0;refresh(true);item(target);is=items.indexOf(target);
        vs=Math.max(0,options.indexOf(choice(target)));
    }
    void snapshot(){
        history.push(mix());
        while(history.size()>Math.min(32,Math.max(1,25000/Math.max(1,state.selected.size()))))history.removeLast();
    }
    void pick(Skin s){
        if(s==null||current==null||!s.path().equals(current.path))return;
        if(s.equals(inherited(current))){remove(current.path);return;}
        if(s.equals(choice(current)))return;
        if(catalog.unreadable.contains(s)){toast("Источник недоступен. Обнови каталог клавишей F5",true);return;}
        if(previews.containsKey(s)&&previews.get(s)==null){toast("Не удалось открыть PNG",true);return;}
        Thumb t=previews.get(s);
        if(t!=null&&t.model().equals("Модель"))toast("Сложная модель. Для этой замены доступен только PNG.",true);
        snapshot();state.selected.remove(s.path());state.selected.put(s.path(),s.id());
        cs=0;pointed=s;mark(s);saveSoon();
    }
    void remove(String path){
        if(!state.selected.containsKey(path))return;
        snapshot();state.selected.remove(path);variants();saveSoon();
    }
    void undo(){if(!history.isEmpty())restore(history.pop());}
    void use(Map<String,String> picks){
        snapshot();modal=focus="";restore(picks);
    }
    void random(){
        if(options.isEmpty())return;
        int n=options.size(),idx=ThreadLocalRandom.current().nextInt(n);
        if(n>1&&options.get(idx).equals(effective(current)))idx=(idx+1)%n;
        pick(options.get(idx));vs=idx;hover=null;dirty=true;
    }
    void bundle(){
        if(!busy.isEmpty())return;
        Path jar=host.origin();
        modal=focus="";busy="Собираем JAR с текстурами";progress="";dirty=true;
        IO.submit(()->{
            try{
                Path p=Shelf.build(catalog,jar,store.dir.resolve("dist"),s->progress=s);
                mailbox.add(()->{
                    busy=progress="";
                    toast("Готово   •   "+p.getFileName(),false);host.folder(p.getParent());
                });
            }catch(Exception e){failed(e);}
        });
    }
    Compatibility.Result result;
    int exportTarget=Compatibility.HERE;
    void audit(){
        if(!busy.isEmpty())return;
        modal=focus=progress="";busy="Проверяем текстуры";dirty=true;
        IO.submit(()->{
            try{
                var r=Compatibility.audit(catalog,store.dir,s->progress=s);
                mailbox.add(()->{busy=progress="";result=r;popup("report");});
            }catch(Exception e){failed(e);}
        });
    }
    boolean newMissingReport(){
        if(store.unavailable==0)return false;
        // Do not rewrite the report on every no-op or discard its verification details.
        try(var previous=Files.lines(store.dir.resolve("export.txt"))){
            String prefix="Пропущена замена • ";
            return !previous.filter(s->s.startsWith(prefix)).toList().equals(
                store.liveReport.stream().filter(s->s.startsWith(prefix)).toList());
        }catch(IOException|UncheckedIOException ex){return true;}
    }
    void output(boolean live){
        output(live,Compatibility.HERE);
    }
    void output(boolean live,int target){
        if(!busy.isEmpty())return;
        var picks=mix();
        if(picks.isEmpty()&&!live){toast("Выберите хотя бы одну текстуру",true);return;}
        boolean running=live&&host.currentPack();
        modal=focus="";busy=live?"Применяем сборку":"Собираем ZIP";progress="";dirty=true;
        IO.submit(()->{
            try{
                Path built=picks.isEmpty()?null:store.export(catalog,picks,live,target);
                if(live&&built!=null&&(!running||!store.unchanged||newMissingReport())){
                    try{Files.write(store.dir.resolve("export.txt"),store.liveReport);}
                    catch(IOException e){System.err.println("[Resource Mix] "+e.getMessage());}
                }
                mailbox.add(()->{
                    busy="";
                    if(store.unavailable>0){cs=0;variants();}
                    try{
                        if(live){
                            if(built==null&&!host.active()){toast("Слой уже отключён",false);return;}
                            if(built!=null&&running&&store.unchanged&&host.currentPack()){
                                int bad=store.broken+store.omitted;
                                toast("Уже применено"+(bad==0?"":"   •   Пропущено "+bad),bad>0);return;
                            }
                            host.activate(built);
                            Verification.pending=built==null?null:new Verification(this,built,running);
                            toast(built==null?"Слой Resource Mix отключён":"Проверяем подключение",false);
                        }
                        else{toast("Готово в resourcepacks   •   "+built.getFileName(),false);host.folder(store.packs);}
                        if(built!=null&&store.unavailable>0){
                            toast(live?store.selectionResult():"ZIP готов   •   Пропущено замен "+store.unavailable,true);
                        }else if(built!=null&&(store.omitted+store.broken)>0){
                            toast("Готово "+store.written+"   •   Пропуск "+store.omitted+"   •   Ошибок "+store.broken+"   •   См. «Мои паки»",true);
                        }
                    }catch(Exception e){toast("Ошибка применения • "+e.getMessage(),true);}
                });
            }catch(Exception e){failed(e);}
        });
    }
    void popup(String what){modal=what;focus=what.equals("presets")?"preset":"";selectAll=false;ps=0;hover=null;dirty=true;}
    void savePreset(){
        String n=preset.strip();
        if(n.isBlank()||empty()){toast(n.isBlank()?"Введите название":"Сначала выберите текстуры",true);return;}
        if(state.presets.containsKey(n)){toast("Такое имя уже есть",true);return;}
        state.presets.put(n,mix());preset="";ps=0;saveSoon();toast("Сохранено • "+n,false);
    }
    void share(){
        try{
            if(empty())throw new IOException("Сборка пуста");
            host.clipboard(Storage.code(mix()));toast("Код скопирован",false);
        }catch(Exception e){toast(e.getMessage(),true);}
    }
    void pasteCode(){
        try{
            use(Storage.parse(host.clipboard().strip(),catalog));
            int n=missingCount();
            toast(n==0?"Код загружен":"Код загружен   •   Недоступных замен "+n,n>0);
        }
        catch(Exception e){toast(e instanceof IOException?e.getMessage():"Не удалось прочитать код",true);}
    }
    String field(){return switch(focus){case "baseSearch"->baseQuery;case "q"->q;case "pack"->pack;case "preset"->preset;default->"";};}
    void change(String text){
        text=text.replaceAll("[\\p{Cntrl}§]","");
        int cap=focus.equals("preset")?32:80;
        text=text.substring(0,Math.min(cap,text.length()));selectAll=false;dirty=true;
        switch(focus){
            case "baseSearch"->{baseQuery=text;bases();}
            case "q"->{q=text;refresh(true);}
            case "pack"->{pack=text;vs=0;variants();}
            case "preset"->preset=text;
        }
    }
    void type(String text){if(!focus.isEmpty())change((selectAll?"":field())+text);}
    void backspace(boolean word){
        String s=field();if(s.isEmpty())return;
        change(selectAll?"":word?s.replaceFirst("\\S+\\s*$",""):s.substring(0,s.offsetByCodePoints(s.length(),-1)));
    }
    void escape(){
        if(!modal.isEmpty()){popup("");return;}
        if(!focus.isEmpty()){if(field().isEmpty())focus="";else change("");dirty=true;return;}
        if(choosing&&state.baseChosen){choosing=false;dirty=true;return;}
        if(busy.isEmpty())host.leave();
    }
}
