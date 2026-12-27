import java.io.File;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;

/** Check the privacy delta independently against the signed original, not a patched snapshot. */
class Verify {
    static final String app="com/edadeal/android/", am="Lio/appmetrica/analytics/";
    static final Set<String> classes=Set.of(
        app+"metrics/o",app+"metrics/b",app+"metrics/h",app+"metrics/c",app+"model/widget/a",
        app+"ui/common/navigation/intents/n","com/yandex/varioqub/appmetricaadapter/impl/c","ll/c","qh/g2",
        "com/ybsdk/core/analytics/generated/delegates/CommonEvents","com/my/target/se",
        "com/yandex/passport/internal/usecase/vpn/b","com/yandex/passport/data/network/w",
        "com/yandex/passport/internal/sloth/d","z82/b","com/ybsdk/navigation/NavigationFragment",
        app+"metrics/kits/YandexIdsProvider","com/yandex/passport/internal/report/reporters/a3","tk/k",
        "ph/j4$a",app+"metrics/f","mh/i","io/appmetrica/analytics/impl/Tp","io/appmetrica/analytics/impl/n5",
        "qh/g","qi/b",app+"dto/ConfiguratorRequestJsonAdapter",app+"dto/ConfiguratorRequest_DeviceJsonAdapter",
        app+"dto/ConfiguratorRequest_GeoJsonAdapter",app+"dto/ConfiguratorRequest_AuthJsonAdapter","ai/b");
    static final Set<String> absent=Set.of(
        "Lpro/userx/UserX;->applyUserAttributes","Lpro/userx/UserX;->setUserId",
        am+"AppMetrica;->reportEvent",am+"AppMetrica;->setLocation",am+"AppMetricaYandex;->setUserInfo",
        am+"AppMetrica;->reportAppOpen",am+"AppMetrica;->resumeSession",am+"AppMetrica;->pauseSession",
        am+"AppMetricaYandex;->activatePulse",am+"AppMetrica;->putErrorEnvironmentValue",
        "Lcom/adjust/sdk/Adjust;->trackEvent","Lcom/adjust/sdk/Adjust;->initSdk","Lcom/adjust/sdk/Adjust;->getAdid",
        "Lcom/adjust/sdk/Adjust;->trackThirdPartySharing","Lll/c;->h",
        "Lcom/tapjoy/Tapjoy;->setCustomParameter","Lcom/tapjoy/Tapjoy;->setUserID");
    static String args(Instruction i){
        if(i instanceof FiveRegisterInstruction x)
            return Arrays.toString(Arrays.copyOf(new int[]{x.getRegisterC(),x.getRegisterD(),x.getRegisterE(),x.getRegisterF(),x.getRegisterG()},x.getRegisterCount()));
        if(i instanceof RegisterRangeInstruction x)return x.getStartRegister()+"+"+x.getRegisterCount();
        if(i instanceof ThreeRegisterInstruction x)return x.getRegisterA()+","+x.getRegisterB()+","+x.getRegisterC();
        if(i instanceof TwoRegisterInstruction x)return x.getRegisterA()+","+x.getRegisterB();
        if(i instanceof OneRegisterInstruction x)return ""+x.getRegisterA();
        return "";
    }
    static Map<String,List<String>> read(String path,boolean model)throws Exception{
        var result=new TreeMap<String,List<String>>();
        var container=DexFileFactory.loadDexContainer(new File(path),Opcodes.forApi(35));
        int skipped=0,extra=0,third=0, fourth=0;
        for(var name:container.getDexEntryNames())for(var c:container.getEntry(name).getDexFile().getClasses()){
            String cls=c.getType().substring(1,c.getType().length()-1);
            if(!classes.contains(cls))continue;
            var code=new ArrayList<String>();result.put(cls,code);
            for(var m:c.getMethods()){
                if(cls.equals("ai/b")&&m.getName().equals("privacyCatalog"))continue;
                code.add(m.toString());
                if(m.getImplementation()==null)continue;
                int index=-1;
                String key="";
                for(var i:m.getImplementation().getInstructions()){
                    index++;
                    String op=i.getOpcode().name.replace("/jumbo","");
                    var ref=i instanceof ReferenceInstruction r?r.getReference():null;
                    String text=String.valueOf(ref), simple=text.split("\\(",2)[0];
                    String value=op+" "+args(i)+" "+text+(i instanceof WideLiteralInstruction w?":"+w.getWideLiteral():"");
                    if(model) {
                        String mn=m.getName();
                        if(mn.equals("p") && cls.startsWith(app+"dto/ConfiguratorRequest")){
                            if((cls.endsWith("/ConfiguratorRequestJsonAdapter") && index>=16 && index<22)
                               || (cls.endsWith("_DeviceJsonAdapter") && Set.of(16,46,52).contains((index-4)/6*6+4) && index>=4)
                               || (cls.endsWith("_GeoJsonAdapter") && index>=30 && index<42)){
                                value="nop  null"; fourth++;
                            }
                        }
                        if(cls.equals("qh/g")&&mn.equals("g")&&index==0){code.add("return-void  null");fourth++;}
                        if(cls.equals("qi/b") && Set.of("e","f").contains(mn) && text.equals("Lqi/b;->e:Z")){
                            value="const/4 "+(mn.equals("e")?0:12)+" null:0";fourth++;
                        }
                        if(cls.equals("ai/b") && mn.equals("k") && index==89){
                            value="move-object 5,0 null";
                            code.add("move-result-object 0 null");
                            code.add("invoke-static [5, 0] Lai/b;->privacyCatalog(Lam2/b0;Lam2/b0$a;)V");
                            fourth+=3;
                        }
                        if(cls.equals("ph/j4$a") && mn.equals("e") && index>=56 && index<=59){
                            value=index==56?"const/4 2 null:0":"nop  null";third++;
                        }
                        if(cls.equals(app+"metrics/f") || cls.equals("mh/i")){
                            boolean main=cls.equals(app+"metrics/f");
                            if(mn.equals("<init>")){
                                if(index==(main?3:1)){value="nop  null";third++;}
                                if(main&&index==15){code.add("return-void  null");third++;}
                            }else if(index==0){
                                if(main&&Set.of("G","u","w").contains(mn)){
                                    code.add("sget-object 0 Lgk2/h0;->a:Lgk2/h0;");
                                    code.add("return-object 0 null");third+=2;
                                }else if(main?Set.of("h","y","z").contains(mn):mn.equals("a")){
                                    code.add("return-void  null");third++;
                                }
                            }
                        }
                        if(cls.equals("io/appmetrica/analytics/impl/Tp")&&mn.equals("g")&&index==0){
                            code.add("const/4 0 null:0");code.add("return 0 null");third+=2;
                        }
                        if(absent.contains(simple) || (Set.of("vpn_connected","is_vpn_enabled").contains(key)
                              && text.startsWith("Ljava/util/Map;->put("))){
                            value="nop  null";skipped++;
                        }
                        if(cls.equals(app+"metrics/o") && m.getName().equals("<init>")){
                            if(index==30){value="const/4 7 null:0";extra++;}
                            if(index==40||index==42){value=value.replace("[5, 9]","[5, 7]");extra++;}
                            if(index==38){
                                String builder=am+"AppMetricaYandexConfig$Builder;";
                                for(String flag:List.of("withAdvIdentifiersTracking","withDataSendingEnabled")){
                                    code.add("invoke-virtual [5, 7] "+builder+"->"+flag+"(Z)"+builder);
                                    code.add("move-result-object 5 null");
                                    extra++;
                                }
                            }
                        }
                        if(cls.equals(app+"metrics/b")&&m.getName().equals("l")){
                            if(index==51){value="const/4 0 null:0";extra++;}
                            if(index==52){value="nop  null";extra++;}
                            if(index==53){value="invoke-static [7, 0] L"+cls+";->m(Lxh2/v;Lcom/adjust/sdk/AdjustAttribution;)V";extra++;}
                        }
                        if(cls.equals("tk/k") && (m.getName().equals("e") || m.getName().equals("N")) && index==0){
                            code.add("return-void  null");extra++;
                        }
                        if(cls.equals(app+"model/widget/a")&&m.getName().equals("t")&&index==0){
                            code.add("return-void  null");extra++;
                        }
                        if(cls.equals("qh/g2")&&m.getName().equals("c")&&index==16){
                            value="invoke-direct [1] Lqh/g2;->n()V";extra++;
                        }
                    }
                    code.add(value);
                    key=ref instanceof StringReference s?s.getString():"";
                }
            }
        }
        if(!classes.equals(result.keySet()))throw new AssertionError("missing classes "+result.keySet());
        if(model && fourth!=42)throw new AssertionError("unexpected Privacy 4 count "+fourth);
        if(model && third!=19)throw new AssertionError("unexpected Privacy 3 count "+third);
        if(model && (skipped!=22 || extra!=12))throw new AssertionError("unexpected patch count "+skipped+" "+extra);
        return result;
    }
    static void checkWeb(String file, boolean privacy)throws Exception{
        var container=DexFileFactory.loadDexContainer(new File(file),Opcodes.forApi(35));
        int found=0;
        for(var n:container.getDexEntryNames()) {
            var c=container.getEntry(n).getDexFile().getClasses().stream().filter(x -> x.getType().equals("Lhp/c$b;")).findFirst().orElse(null);
            if(c==null)continue;
            for(var m:c.getMethods())if(m.getName().equals("shouldInterceptRequest")){
                found++;
                var refs=new ArrayList<String>();
                for(var i:m.getImplementation().getInstructions())
                    if(i instanceof ReferenceInstruction r)refs.add(r.getReference().toString());
                if(privacy){
                    int pos=-1;
                    for(String required:List.of("Landroid/webkit/WebResourceRequest;->isForMainFrame()Z",
                        "Landroid/net/Uri;->getHost()Ljava/lang/String;","mc.yandex.ru","api.edadeal.ru",
                        "Landroid/webkit/WebResourceRequest;->getMethod()Ljava/lang/String;", "GET",
                        "Landroid/net/Uri;->getPath()Ljava/lang/String;","/api/ads/[^/]+/get","No Content",
                        "Landroid/webkit/WebResourceRequest;->isForMainFrame()Z",
                        "Landroid/webkit/WebResourceRequest;->getMethod()Ljava/lang/String;", "POST",
                        "Landroid/net/Uri;->getHost()Ljava/lang/String;", "clck.yandex.ru",
                        "Landroid/net/Uri;->getPath()Ljava/lang/String;", "/click")){
                        int next=refs.subList(pos+1,refs.size()).indexOf(required);
                        if(next<0)throw new AssertionError("missing or misplaced "+required);
                        pos+=next+1;
                    }
                }else if(refs.contains("clck.yandex.ru") || refs.contains("mc.yandex.ru") || refs.contains("/api/ads/[^/]+/get"))throw new AssertionError("Unexpected privacy filter");
            }
        }
        if(found!=1)throw new AssertionError("Unexpected WebView count");
    }
    static void checkFilter(String file, boolean privacy)throws Exception{
        var container=DexFileFactory.loadDexContainer(new File(file),Opcodes.forApi(35));
        int count=0;
        for(var n:container.getDexEntryNames()){
            var c=container.getEntry(n).getDexFile().getClasses().stream().filter(x->x.getType().equals("Lai/b;")).findFirst().orElse(null);
            if(c==null)continue;
            for(var m:c.getMethods())if(m.getName().equals("privacyCatalog")){
                count++;
                var names=new ArrayList<String>();
                int removeCount=0;
                for(var ins:m.getImplementation().getInstructions())if(ins instanceof ReferenceInstruction r){
                    if(r.getReference() instanceof StringReference s)names.add(s.getString());
                    if(r.getReference().toString().equals("Lam2/b0$a;->m(Ljava/lang/String;)Lam2/b0$a;"))removeCount++;
                }
                var remove=new HashSet<>(List.of("X-ADID","X-YA-UUID","X-YA-DEVICE-ID","X-Device-Init-Timestamp","X-Device-Install-Referrer","X-Device-Ram-Class","X-Device-Manufacturer","X-Device-Model","X-Device-Timezone","X-Real-Position-Accuracy","X-Real-Position-Latitude","X-Real-Position-Longitude","X-Real-Locality-GeoID","X-Real-Locality-CountryGeoID","X-App-Open-Ad-Bidder-Token","X-Interstitial-Ad-Bidder-Token","X-Rewarded-Ad-Bidder-Token"));
                var actual=new HashSet<String>();
                for(String s:names)if(s.startsWith("X-"))actual.add(s);
                if(!actual.equals(remove)||removeCount!=actual.size())throw new AssertionError("unexpected header set");
                if(!names.containsAll(List.of("GET","api.edadeal.ru","bfg.edadeal.ru","/api/teleport/api","deviceId","deviceid")))throw new AssertionError("unexpected scope");
            }
        }
        if(count!=(privacy?1:0))throw new AssertionError("unexpected filter count");
    }
    public static void main(String[] files)throws Exception{
        if(files.length!=5)throw new IllegalArgumentException("original.apk standard.apk duxxed.apk privacy.apk combined.apk");
        var privacy=read(files[0],true); var baseline=read(files[0],false);
        for(int i=1;i<files.length;i++){
            checkWeb(files[i],i>2); checkFilter(files[i],i>2); var expected=i<=2?baseline:privacy; var actual=read(files[i],false);
            for(String c:classes)if(!expected.get(c).equals(actual.get(c))){
                var x=expected.get(c);var y=actual.get(c);int k=0;
                while(k<Math.min(x.size(),y.size())&&x.get(k).equals(y.get(k)))k++;
                throw new AssertionError(c+" "+new File(files[i]).getName()+" instruction "+k+" lengths "+x.size()+"/"+y.size());
            }
            System.out.println("PASS analytics delta, "+classes.size()+" classes: "+new File(files[i]).getName());
        }
    }
}
