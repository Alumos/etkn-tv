package xyz.etkn.tv;

import org.json.*;
import java.util.*;
import java.util.regex.*;

final class CloudResources {
    static final class Resource {
        final String provider;
        final JSONObject source;
        Resource(String provider,JSONObject source){this.provider=provider;this.source=source;}
    }
    /** 资源标签：text 为展示文案，tone 决定底色（default/success/warning/info）。 */
    static final class Chip {
        final String text,tone;
        Chip(String text,String tone){this.text=text;this.tone=tone;}
    }
    static List<Resource> parse(String provider,JSONObject payload,Integer season)throws JSONException {
        List<Resource> result=new ArrayList<>();
        if(provider.equals("pt")){
            JSONArray raw=payload.optJSONArray("results");
            if(raw==null)raw=payload.optJSONArray("items");
            if(raw==null)return result;
            for(int i=0;i<raw.length();i++){
                JSONObject entry=raw.optJSONObject(i);if(entry==null)continue;
                JSONObject item=entry.optJSONObject("item");
                JSONObject meta=entry.optJSONObject("meta");
                JSONObject flat=new JSONObject(item!=null?item.toString():entry.toString());
                if(meta!=null)flat.put("meta",new JSONObject(meta.toString()));
                flat.put("passed",!entry.has("passed")||entry.optBoolean("passed",true));
                if(!entry.optString("reject_reason").isEmpty())flat.put("reject_reason",entry.optString("reject_reason"));
                flat.put("score",entry.optInt("score",0));
                if(entry.has("washing_level")&&!entry.isNull("washing_level"))flat.put("washing_level",entry.optInt("washing_level",0));
                if(!entry.optString("washing_label").isEmpty())flat.put("washing_label",entry.optString("washing_label"));
                if(meta!=null&&meta.has("season")&&!meta.isNull("season"))flat.put("season_number",meta.optInt("season"));
                result.add(new Resource("pt",flat));
            }
            return result;
        }
        for(JSONObject parent:EtknApi.rows(payload)) {
            JSONArray versions=provider.equals("shared_pool")?parent.optJSONArray("versions"):null;
            if(versions==null||versions.length()==0){add(result,provider,new JSONObject(parent.toString()),season);continue;}
            Map<String,List<JSONObject>> groups=new LinkedHashMap<>();
            for(int i=0;i<versions.length();i++){
                JSONObject version=versions.optJSONObject(i);if(version==null)continue;
                JSONObject exact=new JSONObject(version.toString());
                // A parent is a display shell. Never inherit its SHA1, source ID or files.
                for(String key:new String[]{"title","name","tmdb_id","season_number","pan_type","release_year","year","poster_path"})
                    if(!exact.has(key)||exact.isNull(key)||exact.optString(key).isEmpty())if(parent.has(key))exact.put(key,parent.get(key));
                exact.remove("versions");
                groups.computeIfAbsent(sharedVersionKey(exact,i),key->new ArrayList<>()).add(exact);
            }
            int index=0;
            for(List<JSONObject> sources:groups.values()){
                sources.sort(Comparator.comparingInt(item->transferLabel(new Resource(provider,item)).equals("可转存")?0:1));
                JSONObject exact=new JSONObject(sources.get(0).toString());int count=0;JSONArray alternatives=new JSONArray();
                for(JSONObject source:sources){count+=Math.max(1,source.optInt("_shared_pool_source_count",source.optInt("source_count",1)));if(alternatives.length()<20)alternatives.put(source);}
                exact.put("_version_index",++index);exact.put("_version_count",groups.size());exact.put("_shared_pool_source_count",count);exact.put("_shared_pool_alternative_sources",alternatives);
                add(result,provider,exact,season);
            }
        }
        return result;
    }
    private static String sharedVersionKey(JSONObject item,int fallback)throws JSONException{
        JSONObject exact=sharedSource(item);
        for(String key:new String[]{"logical_group_id","content_version_key"})if(!exact.optString(key).trim().isEmpty())return key+":"+exact.optString(key).trim().toUpperCase(Locale.ROOT);
        String sha=firstValue(exact,"sha1","file_sha1");if(!sha.isEmpty())return "sha1:"+sha.toUpperCase(Locale.ROOT);
        JSONObject map=exact.optJSONObject("best_asset_map");StringBuilder episodes=new StringBuilder();
        if(map!=null)for(Iterator<String> keys=map.keys();keys.hasNext();){String episode=keys.next();JSONObject asset=map.optJSONObject(episode);if(asset==null)continue;String hash=firstValue(asset,"sha1","file_sha1");if(!hash.isEmpty())episodes.append(episode).append(':').append(hash).append('|');}
        if(episodes.length()>0)return "episode_sha1:"+episodes.toString().toUpperCase(Locale.ROOT);
        String source=firstValue(exact,"source_id","source_ref_id","id","hub_id");return source.isEmpty()?"row:"+fallback:"source_id:"+source.toUpperCase(Locale.ROOT);
    }
    private static void add(List<Resource> rows,String provider,JSONObject item,Integer requested){
        Integer season=season(item);if(requested!=null&&((season==null&&provider.equals("shared_pool"))||(season!=null&&!requested.equals(season))))return;
        rows.add(new Resource(provider,item));
    }
    static Integer season(JSONObject item){
        if(item.has("season_number")&&!item.isNull("season_number"))return item.optInt("season_number");
        Matcher matcher=Pattern.compile("(?i)(?:第\\s*|\\bS|Season\\s*)(\\d{1,3})(?:\\s*季|\\b)").matcher(EtknApi.title(item));
        return matcher.find()?Integer.valueOf(matcher.group(1)):null;
    }
    static JSONObject sharedSource(JSONObject original)throws JSONException {
        JSONObject exact=new JSONObject(original.toString()),group=exact.optJSONObject("logical_group");
        for(String key:new String[]{"logical_group_id","content_version_key","best_asset_map"})if((!exact.has(key)||exact.isNull(key))&&group!=null&&group.has(key))exact.put(key,group.get(key));
        Object map=exact.opt("best_asset_map");if(map instanceof String){try{exact.put("best_asset_map",new JSONObject((String)map));}catch(JSONException ignored){exact.put("best_asset_map",new JSONObject());}}
        return exact;
    }
    static String label(Resource row,int index){
        JSONObject value=row.source;StringBuilder text=new StringBuilder((index+1)+". "+EtknApi.title(value));
        for(String key:new String[]{"resolution","quality","video_codec","release_group","share_size","size_text","progress_text"})if(!value.optString(key).isEmpty())text.append("  ·  ").append(value.optString(key));
        return text.toString();
    }
    /** 共享池版本序号：父卡聚合多个版本时显示“版本 2/5”，单一版本留空。 */
    static String versionLabel(Resource row){
        int count=row.source.optInt("_version_count",0),index=row.source.optInt("_version_index",0);
        return count>1?"版本 "+index+"/"+count:"";
    }
    /** 共享池获取方式：有效分享通道走转存，否则秒传；re0/频道留空。 */
    static String transferLabel(Resource row){
        if(!row.provider.equals("shared_pool"))return "";
        JSONObject channel=row.source.optJSONObject("share_channel");if(channel==null)channel=row.source.optJSONObject("logical_season_share_channel");
        String status=row.source.optString("share_channel_status",channel==null?"":channel.optString("status","")).toLowerCase(Locale.ROOT);
        if(row.source.optBoolean("share_transfer_available")||row.source.optBoolean("has_valid_share_channel"))return "可转存";
        String mode=row.source.optString("preferred_transfer_mode",row.source.optString("transfer_mode","")).toLowerCase();
        return mode.equals("share")||status.equals("valid")?"可转存":"可秒传";
    }
    /** 资源标签集合，最多 10 个；纯函数便于离线测试。 */
    static List<Chip> chips(Resource row){
        JSONObject value=row.source;List<Chip> chips=new ArrayList<>();Set<String> seen=new HashSet<>();
        if(row.provider.equals("pt")){
            String siteName=value.optString("site_name",value.optString("site_key","PT")).trim();
            push(chips,seen,siteName,"info");
            String epLabel=ptEpisodeLabel(row);
            if(!epLabel.isEmpty()){
                JSONObject meta=value.optJSONObject("meta");
                boolean complete=meta!=null&&meta.optBoolean("is_complete_season");
                push(chips,seen,epLabel,complete?"success":"info");
            }
            JSONObject meta=value.optJSONObject("meta");
            if(meta!=null){
                push(chips,seen,meta.optString("resolution").trim(),"success");
                String dr=meta.optString("dynamic_range").trim();
                if(!dr.isEmpty()&&!dr.equalsIgnoreCase("SDR"))push(chips,seen,dr,"warning");
                push(chips,seen,meta.optString("source").trim(),"default");
                push(chips,seen,meta.optString("video_codec").trim(),"default");
                push(chips,seen,meta.optString("audio_codec").trim(),"default");
                if(meta.optBoolean("has_chinese_audio"))push(chips,seen,"国语","success");
                if(meta.optBoolean("has_special_sub"))push(chips,seen,"特效字幕","warning");
                else if(meta.optBoolean("has_chinese_sub"))push(chips,seen,"中字","info");
                JSONArray badges=meta.optJSONArray("badges");
                if(badges!=null)for(int i=0;i<badges.length();i++){
                    String b=badges.optString(i).trim();
                    if(!b.isEmpty())push(chips,seen,b,"default");
                }
                String group=meta.optString("release_group").trim();
                if(!group.isEmpty())push(chips,seen,group,"default");
            }
            return chips;
        }
        push(chips,seen,panTypeLabel(value.optString("pan_type")),"default");
        push(chips,seen,sizeText(value),"default");
        push(chips,seen,firstValue(value,"video_resolution","resolution","resolution_display"),"success");
        String effect=firstValue(value,"effect","effect_key","effect_display","hdr_type","dynamic_range","source");
        if(!effect.isEmpty()&&!effect.equalsIgnoreCase("SDR")&&!effect.equalsIgnoreCase("channel")&&!effect.equals("共享秒传")&&!effect.equals("可秒传"))push(chips,seen,effect,"warning");
        push(chips,seen,codecLabel(value),"default");
        push(chips,seen,frameRateLabel(value),"default");
        push(chips,seen,episodeProgress(value),"info");
        int sourceCount=value.optInt("_shared_pool_source_count",0);if(sourceCount>1)push(chips,seen,"共享源 "+sourceCount,"info");
        JSONArray labels=value.optJSONArray("tag_labels");
        if(labels!=null)for(int i=0;i<labels.length();i++){
            String label=labels.optString(i);
            if(!label.isEmpty())push(chips,seen,label,label.contains("一致")||label.contains("完结")||label.contains("完整")?"success":"default");
        }
        if(value.optBoolean("is_clean_version"))push(chips,seen,"纯净版","warning");
        if(value.optBoolean("is_animation"))push(chips,seen,"动漫","success");
        if(value.optBoolean("is_short_drama"))push(chips,seen,"短剧","info");
        if(row.provider.equals("re0")){
            if(value.optBoolean("already_owned"))push(chips,seen,"已解锁","success");
            else{
                double points=value.optDouble("unlock_points",0);
                push(chips,seen,points<=0?"免费":String.format(java.util.Locale.ROOT,"%.0f 积分",points),"warning");
            }
            String completion=value.optString("_completion_label");
            if(!completion.isEmpty())push(chips,seen,completion,completion.contains("完整")?"success":"default");
            String quality=value.optString("quality");
            if(!quality.isEmpty()&&!"[]".equals(quality))push(chips,seen,quality,"default");
        }
        if(row.provider.equals("channel")){
            push(chips,seen,value.optString("message_date"),"info");
            if(!value.optString("source_channel").isEmpty())push(chips,seen,"来源："+value.optString("source_channel"),"info");
        }
        return chips;
    }
    private static void push(List<Chip> chips,Set<String> seen,String text,String tone){
        if(text==null||text.isEmpty()||!seen.add(text)||chips.size()>=10)return;
        chips.add(new Chip(text,tone));
    }
    static String panTypeLabel(String type){
        if(type==null||type.isEmpty())return "115网盘";
        String value=type.toLowerCase();
        if(value.equals("115"))return "115网盘";
        if(value.equals("rapid115")||value.equals("rapid")||value.equals("shared_pool"))return "115秒传";
        if(value.equals("magnet"))return "磁力";
        if(value.equals("ed2k"))return "ED2K";
        if(value.equals("bt"))return "BT";
        if(type.equals("离线"))return "离线";
        return type.toUpperCase(java.util.Locale.ROOT);
    }
    /** 体积：优先展示服务端文本，否则按字节换算。 */
    static String sizeText(JSONObject source){
        for(String key:new String[]{"share_size","size_text"}){
            String provided=source.optString(key);
            if(!provided.isEmpty())return provided;
        }
        double bytes=0;
        for(String key:new String[]{"total_size","size","file_size","size_bytes"}){
            double value=source.optDouble(key,0);
            if(value>0){bytes=value;break;}
        }
        if(bytes<=0)return "";
        String[] units={"B","KB","MB","GB","TB"};int index=0;
        while(bytes>=1024&&index<units.length-1){bytes/=1024;index++;}
        return String.format(java.util.Locale.ROOT,index==0?"%.0f %s":index==1?"%.1f %s":"%.2f %s",bytes,units[index]);
    }
    /** 集数进度：progress_text “24/24” 或 current/total、file_count。 */
    static String episodeProgress(JSONObject value){
        String progress=value.optString("progress_text").trim();
        if(progress.matches("\\d+\\s*/\\s*\\d+"))return progress.replace(" ","")+" 集";
        double current=value.optDouble("progress_current",value.optDouble("episode_available",-1)),total=value.optDouble("progress_total",value.optDouble("episode_total",0));
        if(current>=0&&total>0)return String.format(java.util.Locale.ROOT,"%.0f/%.0f 集",current,total);
        int count=value.optInt("file_count",0);
        return count>0?count+" 集":"";
    }
    static String codecLabel(JSONObject value){
        String text=firstValue(value,"video_codec","codec");
        return text.isEmpty()||text.equalsIgnoreCase("未知")?"":text;
    }
    /** 帧率：“24000/1001” 折算为 “23.976 fps”。 */
    static String frameRateLabel(JSONObject value){
        String raw=firstValue(value,"frame_rate","fps").replace("fps","").replace("FPS","").trim();
        if(raw.isEmpty())return "";
        try{
            Matcher fraction=Pattern.compile("^(\\d+(?:\\.\\d+)?)\\s*/\\s*(\\d+(?:\\.\\d+)?)$").matcher(raw);
            double number=fraction.matches()?Double.parseDouble(fraction.group(1))/Double.parseDouble(fraction.group(2)):Double.parseDouble(raw);
            if(number>0){
                String formatted=String.format(java.util.Locale.ROOT,"%.3f",number).replaceAll("0+$","").replaceAll("\\.$","");
                return formatted+" fps";
            }
        }catch(NumberFormatException ignored){}
        return raw+" fps";
    }
    /** 依次在资源本体与 version_summary/summary_json 等嵌套摘要里找第一个非空字段。 */
    static String firstValue(JSONObject source,String...keys){
        for(JSONObject container:containers(source)){
            for(String key:keys){
                if(!container.has(key)||container.isNull(key))continue;
                String text=container.optString(key).trim();
                if(!text.isEmpty()&&!text.equalsIgnoreCase("unknown")&&!text.equals("未知")&&!text.equals("[]"))return text;
            }
        }
        return "";
    }
    private static List<JSONObject> containers(JSONObject source){
        List<JSONObject> list=new ArrayList<>();list.add(source);
        for(String key:new String[]{"version_summary","summary_json","media_signature_json","rapid_meta_json"}){
            Object value=source.opt(key);if(value==null)continue;
            if(value instanceof JSONObject)list.add((JSONObject)value);
            else if(value instanceof String){
                try{list.add(new JSONObject((String)value));}catch(JSONException ignored){}
            }
        }
        return list;
    }

    // ---------- PT 电视端展示、筛选、排序与确认助手 ----------

    /** TV 端优先展示更易阅读的中文副标题，缺失时回退原始种子名。 */
    static String ptHeadline(Resource row){
        if(row==null||row.source==null)return "未命名种子";
        String sub=row.source.optString("subtitle").trim();
        String raw=row.source.optString("title").trim();
        if(sub.length()>=4)return sub;
        return raw.isEmpty()?(sub.isEmpty()?"未命名种子":sub):raw;
    }
    /** 当副标题提升为主标题时，次行展示原始种子名；否则展示命中的洗版规则说明。 */
    static String ptSecondaryTitle(Resource row){
        if(row==null||row.source==null)return "";
        String sub=row.source.optString("subtitle").trim();
        String raw=row.source.optString("title").trim();
        if(sub.length()>=4&&!raw.isEmpty()&&!raw.equals(sub))return raw;
        if(row.source.optInt("washing_level",0)>0){
            String label=row.source.optString("washing_label").trim();
            if(!label.isEmpty())return "命中洗版："+label;
        }
        return "";
    }
    static String ptPromoLabel(Resource row){
        if(row==null||row.source==null)return "";
        double dl=row.source.has("download_factor")?row.source.optDouble("download_factor",1.0):1.0;
        double ul=row.source.has("upload_factor")?row.source.optDouble("upload_factor",1.0):1.0;
        if(dl==0.0)return ul>=2.0?"2X Free":"Free";
        if(dl>0.0&&dl<1.0)return Math.round(dl*100)+"%";
        return "";
    }
    static boolean ptIsFree(Resource row){
        return row!=null&&row.source!=null&&row.source.has("download_factor")&&row.source.optDouble("download_factor",1.0)==0.0;
    }
    static boolean ptIsCompleteSeason(Resource row){
        if(row==null||row.source==null)return false;
        JSONObject meta=row.source.optJSONObject("meta");
        return meta!=null&&meta.optBoolean("is_complete_season");
    }
    static boolean ptPassed(Resource row){
        return row==null||row.source==null||!row.source.has("passed")||row.source.optBoolean("passed",true);
    }
    static String ptEpisodeLabel(Resource row){
        if(row==null||row.source==null)return "";
        JSONObject meta=row.source.optJSONObject("meta");
        if(meta==null)return "";
        StringBuilder sb=new StringBuilder();
        if(meta.has("season")&&!meta.isNull("season")){
            int s=meta.optInt("season",-1);
            if(s>=0){
                sb.append(String.format(Locale.ROOT,"S%02d",s));
                if(meta.has("season_end")&&!meta.isNull("season_end")){
                    int sEnd=meta.optInt("season_end",-1);
                    if(sEnd>s)sb.append(String.format(Locale.ROOT,"-S%02d",sEnd));
                }
            }
        }
        boolean hasStart=meta.has("episode_start")&&!meta.isNull("episode_start");
        if(hasStart){
            int eStart=meta.optInt("episode_start",-1);
            if(eStart>=0){
                sb.append(String.format(Locale.ROOT,"E%02d",eStart));
                if(meta.has("episode_end")&&!meta.isNull("episode_end")){
                    int eEnd=meta.optInt("episode_end",-1);
                    if(eEnd>eStart)sb.append(String.format(Locale.ROOT,"-E%02d",eEnd));
                }
            }
        }else if(meta.optBoolean("is_complete_season")){
            if(sb.length()>0)sb.append(" ");
            sb.append("全季");
        }else if(meta.optBoolean("is_season_pack")){
            if(sb.length()>0)sb.append(" ");
            sb.append("季包");
        }
        return sb.toString();
    }
    static String ptResolutionBucket(Resource row){
        if(row==null||row.source==null)return "other";
        JSONObject meta=row.source.optJSONObject("meta");
        String res=(meta==null?"":meta.optString("resolution")).toLowerCase(Locale.ROOT);
        if(res.isEmpty())res=row.source.optString("title").toLowerCase(Locale.ROOT);
        if(res.contains("2160")||res.contains("4k")||res.contains("uhd"))return "4K";
        if(res.contains("1080"))return "1080p";
        return "other";
    }
    /** 卡片首行右侧高对比关键指标胶囊：洗版优先级、促销、H&R、做种数、体积。 */
    static List<Chip> ptKpiChips(Resource row){
        List<Chip> list=new ArrayList<>();
        if(row==null||row.source==null)return list;
        int wash=row.source.optInt("washing_level",0);
        if(wash>0)list.add(new Chip("洗版 P"+wash,"warning"));
        String promo=ptPromoLabel(row);
        if(!promo.isEmpty())list.add(new Chip(promo,promo.contains("Free")?"success":"info"));
        if(row.source.optBoolean("hit_and_run"))list.add(new Chip("H&R","danger"));
        int seeders=row.source.optInt("seeders",0);
        list.add(new Chip("↑"+seeders,seeders>=5?"success":(seeders>0?"warning":"danger")));
        String size=sizeText(row.source);
        if(!size.isEmpty())list.add(new Chip(size,"default"));
        return list;
    }
    static Map<String,Integer> ptSiteCounts(List<Resource> rows,boolean showRejected){
        Map<String,Integer> counts=new LinkedHashMap<>();
        if(rows==null)return counts;
        for(Resource row:rows){
            if(!showRejected&&!ptPassed(row))continue;
            String key=row.source.optString("site_key").trim();
            if(key.isEmpty())continue;
            counts.put(key,counts.getOrDefault(key,0)+1);
        }
        return counts;
    }
    static String ptSiteName(List<Resource> rows,String siteKey){
        if(rows!=null&&siteKey!=null&&!siteKey.isEmpty()){
            for(Resource row:rows){
                if(siteKey.equals(row.source.optString("site_key").trim())){
                    String name=row.source.optString("site_name").trim();
                    if(!name.isEmpty())return name;
                }
            }
        }
        return siteKey==null?"":siteKey;
    }
    static List<Resource> filterPT(List<Resource> all,String siteKey,String resolutionBucket,boolean freeOnly,boolean completeOnly,boolean showRejected){
        List<Resource> out=new ArrayList<>();
        if(all==null)return out;
        for(Resource row:all){
            if(!showRejected&&!ptPassed(row))continue;
            if(siteKey!=null&&!siteKey.isEmpty()&&!siteKey.equals(row.source.optString("site_key").trim()))continue;
            if(resolutionBucket!=null&&!resolutionBucket.isEmpty()&&!resolutionBucket.equals(ptResolutionBucket(row)))continue;
            if(freeOnly&&!ptIsFree(row))continue;
            if(completeOnly&&!ptIsCompleteSeason(row))continue;
            out.add(row);
        }
        return out;
    }
    private static int washingRank(Resource row){
        int level=row.source.optInt("washing_level",0);
        if(level<=0)return level<0?99999:9999;
        return level;
    }
    static List<Resource> sortPT(List<Resource> list,String sortMode){
        List<Resource> out=new ArrayList<>(list==null?Collections.emptyList():list);
        String mode=sortMode==null?"recommended":sortMode;
        out.sort((a,b)->{
            boolean pa=ptPassed(a),pb=ptPassed(b);
            if(pa!=pb)return pa?-1:1;
            if("seeders".equals(mode)){
                int cmp=Integer.compare(b.source.optInt("seeders",0),a.source.optInt("seeders",0));
                if(cmp!=0)return cmp;
            }else if("size_asc".equals(mode)){
                int cmp=Long.compare(a.source.optLong("size_bytes",0),b.source.optLong("size_bytes",0));
                if(cmp!=0)return cmp;
            }else if("size_desc".equals(mode)){
                int cmp=Long.compare(b.source.optLong("size_bytes",0),a.source.optLong("size_bytes",0));
                if(cmp!=0)return cmp;
            }else if("free".equals(mode)){
                int cmp=Integer.compare(ptIsFree(a)?0:1,ptIsFree(b)?0:1);
                if(cmp!=0)return cmp;
            }
            int washCmp=Integer.compare(washingRank(a),washingRank(b));
            if(washCmp!=0)return washCmp;
            int seedCmp=Integer.compare(b.source.optInt("seeders",0),a.source.optInt("seeders",0));
            if(seedCmp!=0)return seedCmp;
            int prioA=a.source.optInt("site_priority",0);if(prioA<=0)prioA=999;
            int prioB=b.source.optInt("site_priority",0);if(prioB<=0)prioB=999;
            int prioCmp=Integer.compare(prioA,prioB);
            if(prioCmp!=0)return prioCmp;
            int factorCmp=Double.compare(a.source.optDouble("download_factor",1.0),b.source.optDouble("download_factor",1.0));
            if(factorCmp!=0)return factorCmp;
            int scoreCmp=Integer.compare(b.source.optInt("score",0),a.source.optInt("score",0));
            if(scoreCmp!=0)return scoreCmp;
            return Long.compare(b.source.optLong("size_bytes",0),a.source.optLong("size_bytes",0));
        });
        return out;
    }
    static String ptConfirmMessage(Resource row){
        JSONObject s=row.source;
        StringBuilder sb=new StringBuilder();
        String title=s.optString("title").trim();
        String sub=s.optString("subtitle").trim();
        if(!sub.isEmpty())sb.append(sub).append("\n");
        if(!title.isEmpty()&&!title.equals(sub))sb.append(title).append("\n");
        sb.append("\n");
        String site=s.optString("site_name",s.optString("site_key","PT"));
        String size=sizeText(s);
        int seeders=s.optInt("seeders",0),leechers=s.optInt("leechers",0);
        String promo=ptPromoLabel(row);
        sb.append("站点：").append(site);
        if(!size.isEmpty())sb.append("  ·  大小：").append(size);
        sb.append("\n做种：").append(seeders).append("  ·  下载：").append(leechers);
        sb.append("  ·  促销：").append(promo.isEmpty()?"正常计流":promo);
        List<String> specs=new ArrayList<>();
        for(Chip c:chips(row))if(!c.text.equals(site))specs.add(c.text);
        if(!specs.isEmpty())sb.append("\n规格：").append(String.join(" / ",specs));
        if(s.optInt("washing_level",0)>0){
            sb.append("\n洗版：P").append(s.optInt("washing_level"));
            String wl=s.optString("washing_label").trim();
            if(!wl.isEmpty())sb.append("（").append(wl).append("）");
        }
        if(!ptPassed(row)&&!s.optString("reject_reason").trim().isEmpty()){
            sb.append("\n⚠ 过滤提示：").append(s.optString("reject_reason").trim());
        }
        if(s.optBoolean("hit_and_run")){
            sb.append("\n\n⚠ 此种子含 H&R 考核标记，请确认站点保种要求后再推送！");
        }
        sb.append("\n\n确认后将推送至服务端默认/站点下载器，下载完成后自动整理入库。");
        return sb.toString();
    }
    static JSONObject ptAcquirePayload(Resource row,JSONObject item,Integer wantedSeason,String type)throws JSONException{
        JSONObject s=row.source;
        JSONObject body=new JSONObject()
            .put("site_key",s.optString("site_key"))
            .put("guid",s.optString("guid"))
            .put("title",s.optString("title"))
            .put("subtitle",s.optString("subtitle"))
            .put("download_url",s.optString("download_url"))
            .put("detail_url",s.optString("detail_url"))
            .put("size_bytes",s.optLong("size_bytes",0))
            .put("tmdb_id",item==null?"":item.optString("id"))
            .put("media_type",type==null?"":type)
            .put("media_title",item==null?"":EtknApi.title(item))
            .put("poster_path",item==null?"":item.optString("poster_path"))
            .put("release_date",item==null?"":item.optString("release_date",item.optString("first_air_date")));
        Integer effectiveSeason=wantedSeason!=null?wantedSeason:(s.has("season_number")&&!s.isNull("season_number")?s.optInt("season_number"):null);
        if(effectiveSeason!=null&&effectiveSeason>=0)body.put("season",effectiveSeason);
        return body;
    }
}
