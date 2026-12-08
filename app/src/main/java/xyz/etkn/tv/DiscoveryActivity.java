package xyz.etkn.tv;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.*;
import java.util.*;

public final class DiscoveryActivity extends TvActivity {
    private String kind="movie",query="";
    private int page=1,totalPages=1,revision,browseRevision,eraIndex;
    private boolean allowed,loadingMore,hasMore;
    private int browseTargetCount;
    private boolean directCloudOpened;
    private GridLayout posterGrid;
    private TextView posterStatus,detailOverview;
    private TextView detailTagline;
    private AlertDialog subscriptionSeasonsDialog;
    private String cloudSource="all";
    private LinearLayout cloudResults;
    private final Map<String,LinearLayout> cloudAreas=new LinkedHashMap<>();
    private final Map<String,Button> cloudSourceButtons=new LinkedHashMap<>();
    private final Map<String,Integer> cloudCounts=new HashMap<>();
    private final List<CloudResources.Resource> ptAllRows=new ArrayList<>();
    private String ptSiteFilter="",ptResFilter="",ptSortMode="recommended",ptDisabledReason="";
    private boolean ptFreeOnly,ptCompleteOnly,ptShowRejected;
    private int ptPageLimit=20;
    private LinearLayout ptListContainer;
    private TextView ptCounterView;
    private JSONObject ptCurrentItem;
    private Integer ptCurrentSeason;
    private String ptCurrentType="movie";
    private static final String[][] PT_SORTS={{"综合推荐","recommended"},{"做种最多","seeders"},{"体积最小","size_asc"},{"体积最大","size_desc"},{"免费优先","free"}};
    private LinearLayout browseView;
    private View browseFocus;
    private HorizontalScrollView menu;
    private View previousFocus;
    private JSONObject selected,person,personPayload;
    private Integer season;
    private JSONArray seasonList;
    private final Deque<Runnable> back=new ArrayDeque<>();
    private final Map<String,TextView> ribbons=new HashMap<>();
    private final Map<String,FrameLayout> artworks=new HashMap<>();
    private final Map<String,JSONObject> ribbonItems=new HashMap<>();
    private final Map<String,JSONArray> castCache=new HashMap<>();
    private final Map<String,JSONObject> optionsCache=new HashMap<>();
    private final Map<String,JSONObject> seriesCache=new HashMap<>();
    private String sortKey="popularity.desc",countryValue="",countryLabel="",languageValue="",languageLabel="",ratingLabel="";
    private Integer ratingIndex,minVote,yearFrom,yearTo;
    private final LinkedHashMap<String,String> includeGenres=new LinkedHashMap<>(),excludeGenres=new LinkedHashMap<>();
    private final LinkedHashMap<String,String> keywordFilters=new LinkedHashMap<>(),studioFilters=new LinkedHashMap<>();
    private boolean hideInLibrary;
    private JSONObject appliedFilterPayload;
    private String appliedQuery="";
    private String searchKind="all";
    private DiscoverySearch mixedSearch=new DiscoverySearch();
    private final Set<String> displayedSearchItems=new HashSet<>();
    private AlertDialog filterDialog;
    private AlertDialog multiChoiceDialog;
    private Button filterConfirmButton;
    private final Map<String,TextView> filterSummaries=new HashMap<>();
    private final Map<String,View> filterTiles=new HashMap<>();
    private static final String[][] SORTS={{"热度降序","popularity.desc"},{"热度升序","popularity.asc"},{"上映日期降序","date.desc"},{"上映日期升序","date.asc"},{"评分降序","vote_average.desc"},{"评分升序","vote_average.asc"}};
    private static final String[] ERA_LABELS={"全部","2020年代","2010年代","2000年代","90年代","80年代","70年代","更早"};
    private static final int[][] ERA_BOUNDS={{0,0},{2020,2029},{2010,2019},{2000,2009},{1990,1999},{1980,1989},{1970,1979},{0,1969}};
    private static final String[] VOTES={"全部","6 分以上","7 分以上","8 分以上","9 分以上"};

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        // 顶部标题与导航收纳为上方向键唤出的菜单；海报墙直接顶到最上方。
        FrameLayout stage=new FrameLayout(this);stage.setBackgroundColor(INK);
        screenScroll=new FocusScroll.Vertical(this);screenScroll.setFillViewport(true);screenScroll.setClipToPadding(false);
        content=column();screenScroll.addView(content);
        stage.addView(screenScroll,new FrameLayout.LayoutParams(-1,-1));
        nav=row();nav.setGravity(Gravity.CENTER_VERTICAL);nav.setBaselineAligned(false);nav.setPadding(dp(12),dp(8),dp(12),dp(8));nav.setClipChildren(false);nav.setClipToPadding(false);
        menu=new HorizontalScrollView(this);menu.setHorizontalScrollBarEnabled(false);menu.setClipChildren(false);menu.setClipToPadding(false);menu.setBackground(capsuleSurface(PANEL));menu.addView(nav,new FrameLayout.LayoutParams(-2,-1));menu.setVisibility(View.GONE);
        FrameLayout.LayoutParams menuBounds=new FrameLayout.LayoutParams(-2,dp(68),Gravity.TOP|Gravity.CENTER_HORIZONTAL);menuBounds.topMargin=dp(12);stage.addView(menu,menuBounds);
        status=text("",13,MUTED);status.setPadding(dp(24),dp(4),dp(24),dp(4));
        FrameLayout.LayoutParams notice=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.START);
        stage.addView(status,notice);
        setContentView(stage);
        appliedFilterPayload=filterPayload();
        appliedQuery=query;
        status.setText("正在检查访问权限…");
        screenScroll.setOnScrollChangeListener((View view,int x,int y,int oldX,int oldY)->{
            if(browseView!=null&&browseView.getParent()!=null&&posterGrid!=null&&hasMore&&!loadingMore&&screenScroll.getChildAt(0)!=null&&y+screenScroll.getHeight()>=screenScroll.getChildAt(0).getHeight()-prefetchDistance(posterGrid))loadPage(page+1);
        });
    }
    @Override protected void onResume(){
        super.onResume();
        async(()->api.get("/api/tv/auth/check_status"),result->{
            JSONObject user=result.optJSONObject("user");allowed=user!=null&&user.optBoolean("can_access_discovery");
            if(!allowed){content.removeAllViews();browseView=null;status.setText("当前账号没有影视探索权限。请检查实例会员与用户模板设置。");return;}
            navigation();
            if(!directCloudOpened&&getIntent().hasExtra("cloudItem")){
                try{selected=new JSONObject(getIntent().getStringExtra("cloudItem"));int number=getIntent().getIntExtra("cloudSeason",-1);season=number>=0?number:null;kind=mediaTypeOf(selected,"movie").equals("tv")?"series":"movie";directCloudOpened=true;showCloud();}
                catch(JSONException error){status.setText("媒体信息无效，请返回详情页重试");}
            }else if(!directCloudOpened&&getIntent().hasExtra("detailItem")){
                try{selected=new JSONObject(getIntent().getStringExtra("detailItem"));directCloudOpened=true;showDetail(selected,null);}
                catch(JSONException error){status.setText("媒体信息无效，请返回搜索重试");}
            }else if(browseView==null&&!directCloudOpened)browse();
        });
    }
    private void navigation(){
        nav.removeAllViews();
        TextView brand=text("影视探索",14,ACCENT);brand.setPadding(dp(18),0,dp(18),0);
        LinearLayout.LayoutParams brandBounds=new LinearLayout.LayoutParams(-2,dp(44));brandBounds.setMargins(0,dp(6),dp(6),0);
        nav.addView(brand,brandBounds);
        if(!appliedQuery.trim().isEmpty())nav("全部",()->switchSearchKind("all"));
        nav("电影",()->switchKind("movie"));
        nav("剧集",()->switchKind("series"));
        nav("搜索",this::searchMedia);
        nav("筛选",this::openFilters);
        nav("重置",()->{openFilters();resetFilters();});
    }
    @Override void nav(String title,Runnable click){super.nav(title,()->{hideMenu();click.run();});}
    private void showMenu(){
        previousFocus=getCurrentFocus();animateMenuIn(menu);
        for(int i=0;i<nav.getChildCount();i++){View child=nav.getChildAt(i);if(child.isFocusable()){child.requestFocus();break;}}
    }
    private void hideMenu(){menu.animate().cancel();menu.setTranslationY(-dp(84));menu.setVisibility(View.GONE);if(previousFocus==null||!previousFocus.isShown()||!previousFocus.requestFocus())content.requestFocus(View.FOCUS_DOWN);}
    @Override public boolean dispatchKeyEvent(android.view.KeyEvent event){
        if(event.getAction()==android.view.KeyEvent.ACTION_DOWN){
            if(event.getKeyCode()==android.view.KeyEvent.KEYCODE_DPAD_UP&&menu.getVisibility()!=View.VISIBLE){
                View focused=getCurrentFocus();
                if(focused==null||focused.focusSearch(View.FOCUS_UP)==null){showMenu();return true;}
            }
            if(event.getKeyCode()==android.view.KeyEvent.KEYCODE_DPAD_DOWN&&menu.getVisibility()==View.VISIBLE){hideMenu();return true;}
        }
        return super.dispatchKeyEvent(event);
    }
    private void switchKind(String target){
        if(!appliedQuery.trim().isEmpty()){switchSearchKind(target);return;}
        if(kind.equals(target))return;
        kind=target;query="";sortKey="popularity.desc";includeGenres.clear();excludeGenres.clear();keywordFilters.clear();studioFilters.clear();
        countryValue="";countryLabel="";languageValue="";languageLabel="";ratingIndex=null;ratingLabel="";minVote=null;eraIndex=0;yearFrom=null;yearTo=null;
        appliedFilterPayload=filterPayload();appliedQuery=query;
        browse();
    }

    // ---------- 海报墙（焦点背景 + 无限滚动） ----------
    private void browse(){browse(true);}
    private void browse(boolean reload){
        ++revision;
        back.clear();selected=null;person=null;personPayload=null;season=null;seasonList=null;detailOverview=null;
        content.setPadding(0,0,0,0);content.setBackground(null);screenScroll.setPadding(0,0,0,0);screenScroll.setClipToPadding(false);
        if(browseView==null)buildBrowseView();
        content.removeAllViews();content.addView(browseView,new LinearLayout.LayoutParams(-1,-2));
        status.setText("");
        if(reload){posterGrid.removeAllViews();ribbons.clear();artworks.clear();ribbonItems.clear();browseFocus=null;posterStatus.setFocusable(false);posterStatus.setOnClickListener(null);mixedSearch=new DiscoverySearch();searchKind="all";displayedSearchItems.clear();navigation();page=1;hasMore=true;loadingMore=false;loadOptions();screenScroll.scrollTo(0,0);int request=revision;afterLayout(posterGrid,()->{if(request==revision){browseTargetCount=gridCapacity(posterGrid,screenScroll,1.5f,0,10);loadPage(1);}});}
        else if(browseFocus!=null){View target=browseFocus;target.post(()->{if(target.isShown())target.requestFocus();});}
    }
    private void buildBrowseView(){
        browseView=column();browseView.setPadding(dp(FocusScroll.MARGIN_DP),0,dp(FocusScroll.MARGIN_DP),0);
        posterGrid=new GridLayout(this);
        posterGrid.setColumnCount(1);
        posterGrid.setClipChildren(false);posterGrid.setClipToPadding(false);
        posterGrid.setPadding(0,dp(FocusScroll.MARGIN_DP),0,dp(FocusScroll.MARGIN_DP));
        LinearLayout.LayoutParams gridBounds=new LinearLayout.LayoutParams(-1,-2);gridBounds.gravity=Gravity.CENTER_HORIZONTAL;gridBounds.topMargin=dp(10);
        browseView.addView(posterGrid,gridBounds);
        watchGridColumns(posterGrid,132,6,72);
        posterStatus=text("",13,MUTED);posterStatus.setGravity(Gravity.CENTER);
        browseView.addView(posterStatus,new LinearLayout.LayoutParams(-1,dp(36)));
    }

    private String genreNames(JSONObject item){
        JSONArray ids=item.optJSONArray("genre_ids");JSONObject options=optionsCache.get(mediaTypeOf(item,kind).equals("tv")?"series":"movie");
        if(ids==null||options==null)return "";
        Map<String,String> labels=new HashMap<>();JSONArray genres=options.optJSONArray("genres");
        if(genres!=null)for(int i=0;i<genres.length();i++){JSONObject genre=genres.optJSONObject(i);if(genre!=null)labels.put(genre.optString("value"),genre.optString("label"));}
        List<String> names=new ArrayList<>();
        for(int i=0;i<ids.length()&&names.size()<2;i++){String label=labels.get(String.valueOf(ids.opt(i)));if(label!=null)names.add(label);}
        return String.join(" / ",names);
    }
    private View discoveryCard(GridLayout grid,JSONObject item,Runnable click){
        LinearLayout card=column();card.setFocusable(true);card.setClickable(true);card.setBackgroundColor(Color.TRANSPARENT);card.setOnClickListener(v->click.run());
        FrameLayout artwork=new FrameLayout(this);artwork.setBackground(shape(PANEL,0));artwork.setClipToOutline(true);shadow(artwork,4);artwork.setForeground(Images.border(dp(12)));card.setClipChildren(false);grid.setClipChildren(false);grid.setClipToPadding(false);
        ImageView poster=new ImageView(this);poster.setScaleType(ImageView.ScaleType.CENTER_CROP);Images.rounded(poster,dp(9));
        artwork.addView(poster,new FrameLayout.LayoutParams(-1,-1));
        // 网页版样式：片名与年份压在海报底部渐变区，不再占用卡片下方空间。
        android.graphics.drawable.GradientDrawable fade=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{Color.TRANSPARENT,Color.argb(70,0,0,0),Color.argb(225,0,0,0)});
        LinearLayout caption=column();caption.setBackground(fade);caption.setPadding(imageDp(6),imageDp(24),imageDp(6),imageDp(4));imageSizeUpdater(caption,()->caption.setPadding(imageDp(6),imageDp(24),imageDp(6),imageDp(4)));
        TextView title=text(EtknApi.title(item),13,Color.WHITE);title.setTypeface(null,Typeface.BOLD);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setShadowLayer(3,0,1,Color.BLACK);title.setPadding(0,0,0,0);
        caption.addView(title,new LinearLayout.LayoutParams(-1,dp(20)));scaleImageText(title,13,20);
        TextView year=text((mediaTypeOf(item,kind).equals("tv")?"剧集":"电影")+" · "+yearOf(item),11,Color.rgb(207,222,231));year.setMaxLines(1);year.setShadowLayer(3,0,1,Color.BLACK);year.setPadding(0,0,0,0);
        caption.addView(year,new LinearLayout.LayoutParams(-1,dp(16)));scaleImageText(year,11,16);
        artwork.addView(caption,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        card.addView(artwork,new LinearLayout.LayoutParams(-1,dp(198)));
        double vote=item.optDouble("vote_average",0);
        if(vote>0){
            TextView rating=chipView("★ "+String.format(Locale.ROOT,"%.1f",vote),Color.argb(205,11,17,26),Color.rgb(247,184,36));
            FrameLayout.LayoutParams bounds=new FrameLayout.LayoutParams(-2,dp(24),Gravity.TOP|Gravity.END);bounds.setMargins(0,dp(6),dp(6),0);
            artwork.addView(rating,bounds);
        }
        String ribbon=statusLabel(item);String id=DiscoverySearch.key(item);
        if(ribbon!=null){
            TextView tag=chipView(ribbon,statusColor(item),Color.WHITE);
            FrameLayout.LayoutParams bounds=new FrameLayout.LayoutParams(-2,dp(24),Gravity.TOP|Gravity.START);bounds.setMargins(dp(6),dp(6),0,0);
            artwork.addView(tag,bounds);ribbons.put(id,tag);
        }
        if(!id.isEmpty()){artworks.put(id,artwork);ribbonItems.put(id,item);}
        addAdaptiveGridItem(grid,card,6,10);fitArtworkHeight(card,artwork,1.5f);
        // 墙内卡片用 w185：无限滚动累积的解码位图约为 w342 的三分之一，避免长刷 OOM。
        String image=EtknApi.tmdbImage(item.optString("poster_path"),"w185");
        if(image.isEmpty())poster.setBackgroundColor(PANEL);else Images.visible(api,image,poster,success->{});
        card.setOnFocusChangeListener((view,hasFocus)->{
            card.setScaleX(hasFocus?FOCUS_SCALE:1f);card.setScaleY(hasFocus?FOCUS_SCALE:1f);card.setTranslationZ(0);shadow(artwork,hasFocus?8:4);
            artwork.setForeground(hasFocus?focusOutline():Images.border(dp(12)));
            if(hasFocus)browseFocus=card;
        });
        return card;
    }
    private TextView chipView(String label,int background,int foreground){
        TextView view=new TextView(this);view.setText(label);view.setTextSize(9);view.setTextColor(foreground);
        view.setGravity(Gravity.CENTER);view.setPadding(dp(8),0,dp(8),0);view.setMinHeight(dp(22));
        view.setBackground(shape(background,0));
        return view;
    }
    private void refreshRibbon(String id){
        TextView tag=ribbons.get(id);FrameLayout artwork=artworks.get(id);JSONObject item=ribbonItems.get(id);
        if(item==null||artwork==null)return;
        String label=statusLabel(item);if(label==null)return;
        if(tag==null){
            tag=chipView(label,statusColor(item),Color.WHITE);
            FrameLayout.LayoutParams bounds=new FrameLayout.LayoutParams(-2,dp(24),Gravity.TOP|Gravity.START);bounds.setMargins(dp(6),dp(6),0,0);
            artwork.addView(tag,bounds);ribbons.put(id,tag);
        }else{tag.setText(label);tag.setBackground(shape(statusColor(item),0));}
    }
    private void loadOptions(){
        if(!appliedQuery.trim().isEmpty()){loadOptions("movie");loadOptions("series");}else loadOptions(kind);
    }
    private void loadOptions(String target){
        if(optionsCache.containsKey(target))return;
        async(()->api.get("/api/tv/discover/options?media_type="+target),result->{if(!optionsCache.containsKey(target))optionsCache.put(target,result);});
    }
    private void loadPage(int target){
        if(!appliedQuery.trim().isEmpty()){loadSearchPage();return;}
        if(!allowed||loadingMore||(target>1&&(!hasMore||target<=page)))return;
        boolean append=target>1;
        loadingMore=true;
        int request=++browseRevision;
        if(!append){
            posterGrid.removeAllViews();ribbons.clear();artworks.clear();ribbonItems.clear();
            posterStatus.setText("正在探索…");
        }else posterStatus.setText("正在加载更多…");
        async(()->{try{return api.post("/api/tv/discover/query/"+kind,queryPayload(target));}catch(EtknApi.AuthException error){throw error;}catch(Exception error){return new JSONObject().put("_loadError",error.getMessage()==null?"加载失败":error.getMessage());}},result->{
            if(request!=browseRevision)return;
            loadingMore=false;
            if(result.has("_loadError")){posterStatus.setText(result.optString("_loadError"));return;}
            List<JSONObject> rows=EtknApi.rows(result);
            totalPages=Math.min(result.optInt("total_pages",1),500);
            for(JSONObject item:rows)discoveryCard(posterGrid,item,()->enterDetail(item));
            page=target;hasMore=!rows.isEmpty()&&page<totalPages;
            String summary=filterSummary();
            if(!append&&rows.isEmpty())posterStatus.setText("暂无匹配结果，可调整筛选或搜索词");
            else posterStatus.setText((hasMore?"已加载 "+posterGrid.getChildCount()+" 项，下滚加载更多":"已经到底，共 "+posterGrid.getChildCount()+" 项")+(summary.isEmpty()?"":"  ·  "+summary));
            if(!append&&!rows.isEmpty()){View first=posterGrid.getChildAt(0);if(first!=null)first.requestFocus();}
            if(hasMore&&posterGrid.getChildCount()<browseTargetCount)loadPage(page+1);
        });
    }
    private void switchSearchKind(String target){
        if(searchKind.equals(target))return;searchKind=target;
        posterGrid.removeAllViews();ribbons.clear();artworks.clear();ribbonItems.clear();displayedSearchItems.clear();
        renderSearchPage();if(mixedSearch.items(target).isEmpty()&&mixedSearch.hasMore(target))loadSearchPage();
    }
    private void renderSearchPage(){
        for(JSONObject item:mixedSearch.items(searchKind))if(displayedSearchItems.add(DiscoverySearch.key(item)))discoveryCard(posterGrid,item,()->enterDetail(item));
        hasMore=mixedSearch.hasMore(searchKind)&&mixedSearch.error(searchKind).isEmpty();
        String error=mixedSearch.error(searchKind);
        posterStatus.setText(error.isEmpty()?(posterGrid.getChildCount()==0?"TMDb 暂无匹配结果":"TMDb 已加载 "+posterGrid.getChildCount()+" 项"+(hasMore?"，下滚加载更多":"")):error);
        posterStatus.setFocusable(!error.isEmpty());posterStatus.setOnClickListener(error.isEmpty()?null:view->loadSearchPage());
        View focused=getCurrentFocus();
        if(browseView.getParent()==content&&menu.getVisibility()!=View.VISIBLE&&(focused==null||!focused.isShown())){
            if(posterGrid.getChildCount()>0)posterGrid.getChildAt(0).requestFocus();else if(!error.isEmpty())posterStatus.requestFocus();
        }
    }
    private void loadSearchPage(){
        if(!allowed||loadingMore||!mixedSearch.hasMore(searchKind))return;
        loadingMore=true;int request=++browseRevision;final String type=searchKind,term=appliedQuery;final DiscoverySearch search=mixedSearch;
        posterStatus.setText("正在搜索 TMDb 电影和剧集…");
        async(()->{try{return api.post("/api/tv/discover/search",search.request(term,type,appliedFilterPayload.optBoolean("hide_in_library")));}catch(EtknApi.AuthException error){throw error;}catch(Exception error){return new JSONObject().put("_loadError","搜索失败，请重试");}},result->{
            if(request!=browseRevision||search!=mixedSearch)return;loadingMore=false;
            if(result.has("_loadError")){hasMore=false;posterStatus.setText("搜索失败，请按确认键重试");posterStatus.setFocusable(true);posterStatus.setOnClickListener(view->loadSearchPage());return;}
            search.accept(result);renderSearchPage();
            if(posterGrid.getChildCount()<browseTargetCount&&hasMore&&browseView.getParent()!=null)loadSearchPage();
        });
    }
    private JSONObject queryPayload(int targetPage)throws JSONException{
        return new JSONObject(appliedFilterPayload.toString()).put("page",targetPage).put("query",appliedQuery);
    }
    private JSONObject filterPayload(){
        try{
        String sort=sortKey;
        if(sort.equals("date.desc"))sort=kind.equals("movie")?"primary_release_date.desc":"first_air_date.desc";
        else if(sort.equals("date.asc"))sort=kind.equals("movie")?"primary_release_date.asc":"first_air_date.asc";
        JSONObject body=new JSONObject().put("sort_by",sort).put("hide_in_library",hideInLibrary);
        if(!includeGenres.isEmpty())body.put("with_genres",String.join(",",includeGenres.keySet()));
        if(!excludeGenres.isEmpty())body.put("without_genres",String.join(",",excludeGenres.keySet()));
        if(!countryValue.isEmpty())body.put("with_origin_country",countryValue);
        if(!languageValue.isEmpty())body.put("with_original_language",languageValue);
        if(yearFrom!=null)body.put("release_date_gte",yearFrom+"-01-01");
        if(yearTo!=null)body.put("release_date_lte",yearTo+"-12-31");
        if(minVote!=null)body.put("vote_average_gte",(double)minVote);
        if(ratingIndex!=null)body.put("rating",(int)ratingIndex);
        body.put("keywords",new JSONArray(keywordFilters.keySet()));
        body.put("studios",new JSONArray(studioFilters.keySet()));
        return body;
        }catch(JSONException error){throw new IllegalStateException(error);}
    }

    // ---------- 详情页（海报、简介与演员表；季度在订阅时选择） ----------
    private void enterDetail(JSONObject item){
        back.push(()->browse(false));
        showDetail(item,null);
    }
    private void enterCloud(){
        final JSONObject item=selected;final Integer fromSeason=season;
        back.push(()->showDetail(item,fromSeason));
        season=null;cloudSource="all";
        showCloud();
    }
    private void showDetail(JSONObject item,Integer seasonNumber){
        selected=item;season=seasonNumber;++revision;
        content.removeAllViews();
        content.setPadding(dp(32),dp(24),dp(32),dp(32));content.setBackground(shape(INK,0));
        screenScroll.setPadding(0,0,0,0);screenScroll.setClipToPadding(false);
        screenScroll.scrollTo(0,0);status.setText("");
        boolean series=mediaTypeOf(item,kind).equals("tv");
        JSONObject seasonEntry=seasonNumber==null?null:findSeason(seasonNumber);
        JSONObject statusSource=seasonEntry!=null?seasonEntry:item;
        int viewport=screenScroll.getHeight()>0?screenScroll.getHeight():getResources().getDisplayMetrics().heightPixels;
        int heroHeight=Math.min(dp(340),Math.max(dp(230),viewport-dp(164)-Math.round(actorWidth()*1.5f)));
        LinearLayout hero=row();hero.setGravity(Gravity.CENTER_VERTICAL);
        ImageView poster=new ImageView(this);poster.setScaleType(ImageView.ScaleType.CENTER_CROP);Images.rounded(poster,dp(10));poster.setForeground(Images.border(dp(10)));
        LinearLayout.LayoutParams posterBounds=new LinearLayout.LayoutParams(Math.round(heroHeight*2f/3f),heroHeight);
        posterBounds.rightMargin=dp(28);
        hero.addView(poster,posterBounds);
        LinearLayout copy=column();
        LinearLayout.LayoutParams copyBounds=new LinearLayout.LayoutParams(0,-1,1);
        LinearLayout titleRow=row();titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text(EtknApi.title(item)+(seasonNumber==null?"":" · 第 "+seasonNumber+" 季"),23,TEXT);
        title.setTypeface(null,Typeface.BOLD);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        String ribbon=statusLabel(statusSource);
        if(ribbon!=null){
            titleRow.addView(chipView(ribbon,statusColor(statusSource),Color.WHITE),new LinearLayout.LayoutParams(-2,dp(26)));
            LinearLayout.LayoutParams titleBounds=new LinearLayout.LayoutParams(0,-2,1);titleBounds.leftMargin=dp(10);titleRow.addView(title,titleBounds);
        }else titleRow.addView(title,new LinearLayout.LayoutParams(-1,-2));
        copy.addView(titleRow,new LinearLayout.LayoutParams(-1,dp(40)));
        TextView meta=text(detailMeta(item,series,statusSource),12,MUTED);meta.setMaxLines(1);meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(meta);
        detailTagline=text("",15,ACCENT);detailTagline.setTypeface(null,Typeface.BOLD);detailTagline.setMaxLines(1);detailTagline.setEllipsize(android.text.TextUtils.TruncateAt.END);detailTagline.setVisibility(View.GONE);copy.addView(detailTagline);updateDetailTagline();
        LinearLayout actions=row();
        actions.addView(button(series?"订阅剧集":subscribeLabel(item,statusSource,null),series?this::chooseSubscriptionSeasons:this::subscribe));
        actions.addView(button("资源搜索",this::enterCloud));
        if(item.optBoolean("in_library")&&!item.optString("media_item_id").isEmpty())actions.addView(button("在片库中观看",()->openLibrary(item)));
        copy.addView(actions);
        detailOverview=text("",12,TEXT);updateDetailOverview();
        detailOverview.setMaxLines(4);detailOverview.setEllipsize(android.text.TextUtils.TruncateAt.END);
        detailOverview.setFocusable(true);detailOverview.setBackground(transparentFocusBackground());detailOverview.setPadding(dp(12),dp(4),dp(4),dp(4));
        detailOverview.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(EtknApi.title(item)).setMessage(detailOverview.getText()).setPositiveButton("关闭",null).show());
        copy.addView(detailOverview,new LinearLayout.LayoutParams(-1,0,1));
        hero.addView(copy,copyBounds);
        content.addView(hero,new LinearLayout.LayoutParams(-1,heroHeight));
        String posterUrl=EtknApi.tmdbImage(item.optString("poster_path"),"w500");
        if(posterUrl.isEmpty())poster.setBackgroundColor(PANEL);else Images.visible(api,posterUrl,poster,success->{});
        View first=actions.getChildAt(0);if(first!=null)first.requestFocus();
        if(series)loadSeriesDetails(item,()->{});
        loadCast(item,series?"series":"movie");
    }
    private String detailMeta(JSONObject item,boolean series,JSONObject statusSource){
        List<String> parts=new ArrayList<>();
        String year=yearOf(item);if(!year.isEmpty())parts.add(year);
        parts.add(series?"剧集":"电影");
        if(series&&statusSource!=item){parts.add(statusSource.optInt("episode_count")+" 集");String air=statusSource.optString("air_date");if(!air.isEmpty())parts.add("首播 "+air);}
        double vote=item.optDouble("vote_average",0);
        if(vote>0)parts.add("★ "+String.format(Locale.ROOT,"%.1f",vote));
        String genres=genreNames(item);if(!genres.isEmpty())parts.add(genres);
        return String.join("  ·  ",parts);
    }
    private JSONObject findSeason(int number){
        if(seasonList==null)return null;
        for(int i=0;i<seasonList.length();i++){JSONObject entry=seasonList.optJSONObject(i);if(entry!=null&&entry.optInt("season_number")==number)return entry;}
        return null;
    }
    private void loadSeriesDetails(JSONObject item,Runnable ready){
        String id=String.valueOf(item.opt("id"));
        JSONObject cached=seriesCache.get(id);
        if(cached!=null){seasonList=cached.optJSONArray("seasons");enrichFromDetails(item,cached);ready.run();return;}
        int request=revision;
        async(()->api.get("/api/tv/discover/series/"+EtknApi.encode(item.optString("id"))),details->{
            if(request!=revision)return;
            seriesCache.put(id,details);
            seasonList=details.optJSONArray("seasons");
            enrichFromDetails(item,details);
            ready.run();
        });
    }
    private void enrichFromDetails(JSONObject item,JSONObject details){
        fillIfEmpty(item,"backdrop_path",details.optString("backdrop_path"));
        fillIfEmpty(item,"overview",details.optString("overview"));
        fillIfEmpty(item,"tagline",details.optString("tagline"));
        if(selected==item){updateDetailOverview();updateDetailTagline();}
    }
    private void updateDetailTagline(){
        if(detailTagline==null)return;String value=detailTagline(selected);detailTagline.setText(value);detailTagline.setVisibility(value.isEmpty()?View.GONE:View.VISIBLE);
    }
    private String detailTagline(JSONObject item){String value=item.optString("Tagline",item.optString("tagline"));return value==null?"":value.trim();}
    private void updateDetailOverview(){
        if(detailOverview==null||selected==null)return;
        JSONObject entry=season==null?null:findSeason(season);
        String value=entry==null?"":entry.optString("overview");if(value.isEmpty())value=selected.optString("overview");
        detailOverview.setText(value.isEmpty()?"暂无简介":value);
    }
    private void loadCast(JSONObject item,String mediaType){
        String id=String.valueOf(item.opt("id"));
        JSONArray cached=castCache.get(id);
        if(cached!=null){renderCast(cached);return;}
        TextView loading=text("正在读取演员…",13,MUTED);content.addView(loading);
        int request=revision;
        async(()->api.get("/api/tv/discover/media/"+mediaType+"/"+EtknApi.encode(id)+"/credits"),result->{
            if(request!=revision)return;
            content.removeView(loading);
            JSONArray cast=result.optJSONArray("cast");
            castCache.put(id,cast);
            if(selected==item){
                fillIfEmpty(item,"backdrop_path",result.optString("backdrop_path"));
                fillIfEmpty(item,"overview",result.optString("overview"));
                updateDetailOverview();updateDetailTagline();
            }
            renderCast(cast);
        });
    }
    private void renderCast(JSONArray cast){
        if(cast==null||cast.length()==0)return;
        content.addView(text("演员（点击查看参演作品）",18,ACCENT));
        HorizontalScrollView scroll=new FocusScroll.Row(this);
        scroll.setHorizontalScrollBarEnabled(false);scroll.setClipToPadding(false);scroll.setPadding(dp(2),dp(10),dp(2),dp(10));
        GridLayout grid=new GridLayout(this);grid.setRowCount(1);grid.setColumnCount(cast.length());grid.setClipChildren(false);grid.setClipToPadding(false);
        scroll.addView(grid);
        content.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        for(int i=0;i<cast.length();i++){
            JSONObject actor=cast.optJSONObject(i);if(actor==null)continue;
            actorCard(grid,actor);
        }
    }
    private int actorWidth(){
        int viewport=screenScroll.getWidth()>0?screenScroll.getWidth():getResources().getDisplayMetrics().widthPixels;
        return Math.max(1,(viewport-content.getPaddingLeft()-content.getPaddingRight()-dp(4))/10-dp(12));
    }
    private void actorCard(GridLayout grid,JSONObject actor){
        int width=actorWidth(),height=Math.round(width*1.5f);
        LinearLayout card=column();card.setBackgroundColor(Color.TRANSPARENT);
        FrameLayout artwork=new FrameLayout(this);
        artwork.setFocusable(true);artwork.setClickable(true);artwork.setOnClickListener(v->enterPerson(actor));
        artwork.setBackground(shape(PANEL,0));artwork.setClipToOutline(true);shadow(artwork,4);artwork.setForeground(Images.border(dp(12)));card.setClipChildren(false);card.setClipToPadding(false);
        ImageView portrait=new ImageView(this);portrait.setScaleType(ImageView.ScaleType.CENTER_CROP);Images.rounded(portrait,dp(9));
        artwork.addView(portrait,new FrameLayout.LayoutParams(-1,-1));
        card.addView(artwork,new LinearLayout.LayoutParams(width,height));
        TextView name=text(actor.optString("name"),11,TEXT);name.setMaxLines(1);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setGravity(Gravity.CENTER);name.setPadding(0,dp(3),0,0);
        card.addView(name,new LinearLayout.LayoutParams(width,dp(17)));
        TextView character=text(actor.optString("character"),9,MUTED);character.setMaxLines(1);character.setEllipsize(android.text.TextUtils.TruncateAt.END);character.setGravity(Gravity.CENTER);character.setPadding(0,0,0,0);
        card.addView(character,new LinearLayout.LayoutParams(width,dp(15)));
        GridLayout.LayoutParams layout=new GridLayout.LayoutParams();layout.width=width;layout.height=height+dp(32);layout.setMargins(dp(6),dp(4),dp(6),dp(4));
        grid.addView(card,layout);
        String image=EtknApi.tmdbImage(actor.optString("profile_path"),"w185");
        if(image.isEmpty())portrait.setBackgroundColor(PANEL);else Images.visible(api,image,portrait,success->{});
        artwork.setOnFocusChangeListener((view,hasFocus)->{artwork.setScaleX(hasFocus?FOCUS_SCALE:1f);artwork.setScaleY(hasFocus?FOCUS_SCALE:1f);shadow(artwork,hasFocus?8:4);artwork.setForeground(hasFocus?focusOutline():Images.border(dp(12)));});
    }
    private void enterPerson(JSONObject actor){
        if(actor.optString("id").isEmpty())return;
        final JSONObject from=selected;final Integer fromSeason=season;
        back.push(()->showDetail(from,fromSeason));
        person=actor;personPayload=null;++revision;
        content.removeAllViews();status.setText("正在读取演员作品…");
        int request=revision;
        async(()->api.get("/api/tv/discover/person/"+EtknApi.encode(actor.optString("id"))+"/credits"),result->{if(request!=revision)return;personPayload=result;renderPerson(result);});
    }
    private void enterWork(JSONObject work){
        final JSONObject payload=personPayload;
        back.push(()->{if(payload!=null)renderPerson(payload);});
        showDetail(work,null);
    }
    private void renderPerson(JSONObject payload){
        ++revision;
        content.removeAllViews();status.setText("");detailOverview=null;
        content.setPadding(0,0,0,0);content.setBackground(null);screenScroll.setPadding(0,0,0,0);screenScroll.setClipToPadding(false);
        JSONObject personInfo=payload.optJSONObject("person");
        JSONArray works=payload.optJSONArray("works");
        LinearLayout header=row();
        ImageView portrait=new ImageView(this);portrait.setScaleType(ImageView.ScaleType.CENTER_CROP);Images.rounded(portrait,dp(10));portrait.setForeground(Images.border(dp(10)));
        LinearLayout.LayoutParams portraitBounds=new LinearLayout.LayoutParams(dp(132),dp(198));portraitBounds.rightMargin=dp(22);portraitBounds.topMargin=dp(6);
        header.addView(portrait,portraitBounds);
        LinearLayout info=column();
        TextView name=text(personInfo==null?"":personInfo.optString("name"),26,TEXT);name.setTypeface(null,Typeface.BOLD);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(name);
        final String biography=personInfo==null?"":personInfo.optString("biography");
        TextView bio=text(biography.isEmpty()?"暂无人物简介":biography,13,MUTED);bio.setMaxLines(7);bio.setEllipsize(android.text.TextUtils.TruncateAt.END);bio.setFocusable(true);bio.setBackground(transparentFocusBackground());bio.setPadding(dp(14),dp(6),dp(6),dp(6));
        bio.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(name.getText()).setMessage(biography.isEmpty()?"暂无人物简介":biography).setPositiveButton("关闭",null).show());
        info.addView(bio);
        header.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        content.addView(header,new LinearLayout.LayoutParams(-1,-2));
        content.addView(text("参演作品（TMDb）",18,ACCENT));
        GridLayout grid=new GridLayout(this);
        watchGridColumns(grid,132,6,72);
        grid.setClipChildren(false);grid.setClipToPadding(false);grid.setPadding(0,dp(FocusScroll.MARGIN_DP),0,dp(FocusScroll.MARGIN_DP));
        content.addView(grid);
        int shown=0;
        if(works!=null)for(int i=0;i<works.length();i++){JSONObject work=works.optJSONObject(i);if(work==null)continue;discoveryCard(grid,work,()->enterWork(work));shown++;}
        status.setText(shown==0?"TMDb 未返回参演作品":"共 "+shown+" 部参演作品，已入库的带缎带标记");
        String image=EtknApi.tmdbImage(personInfo==null?"":personInfo.optString("profile_path"),"w342");
        if(!image.isEmpty())Images.visible(api,image,portrait,success->{});
        if(grid.getChildCount()>0)grid.getChildAt(0).requestFocus();else content.requestFocus(View.FOCUS_DOWN);
    }

    // ---------- 订阅 ----------
    private String subscribeLabel(JSONObject item,JSONObject statusSource,Integer seasonNumber){
        if(statusSource.optBoolean("in_library"))return seasonNumber==null?"已入库 · 再次订阅":"本季已入库 · 再次订阅";
        String status=statusSource.optString("subscription_status","NONE");
        if("SUBSCRIBED".equals(status))return (seasonNumber==null?"已订阅":"本季已订阅")+" · 再次订阅";
        if("WANTED".equals(status))return (seasonNumber==null?"待订阅":"本季待订阅")+" · 再次订阅";
        return seasonNumber==null?"订阅影片":"订阅本季";
    }
    private void subscribe(){
        subscribe(selected,null);
    }
    private void chooseSubscriptionSeasons(){
        final JSONObject item=selected;if(item==null)return;
        status.setText("正在读取季度…");
        loadSeriesDetails(item,()->{
            status.setText("");List<JSONObject> seasons=new ArrayList<>();
            if(seasonList!=null)for(int i=0;i<seasonList.length();i++){JSONObject entry=seasonList.optJSONObject(i);if(entry!=null&&entry.optInt("season_number")>0)seasons.add(entry);}
            seasons.sort(Comparator.comparingInt(entry->entry.optInt("season_number")));
            if(seasons.isEmpty()){new AlertDialog.Builder(this).setTitle("暂无可订阅季度").setPositiveButton("关闭",null).show();return;}
            LinearLayout panel=column();panel.setClipChildren(true);panel.setClipToPadding(true);panel.setPadding(dp(20),dp(12),dp(20),dp(8));
            panel.addView(text(EtknApi.title(item)+" · 选择订阅季度",19,TEXT));
            ScrollView scroll=new FocusScroll.Vertical(this);scroll.setClipToPadding(true);scroll.setClipChildren(true);
            LinearLayout list=column();scroll.addView(list);panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            for(JSONObject entry:seasons){
                int number=entry.optInt("season_number");LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);line.setPadding(0,dp(6),0,dp(6));
                ImageView poster=new ImageView(this);poster.setScaleType(ImageView.ScaleType.CENTER_CROP);Images.rounded(poster,dp(6));poster.setForeground(Images.border(dp(6)));
                LinearLayout.LayoutParams picture=new LinearLayout.LayoutParams(dp(44),dp(66));picture.rightMargin=dp(14);line.addView(poster,picture);
                String image=EtknApi.tmdbImage(entry.optString("poster_path"),"w185");if(image.isEmpty())poster.setBackgroundColor(PANEL);else Images.visible(api,image,poster,ok->{});
                LinearLayout info=column();TextView name=text("第 "+number+" 季 · "+entry.optString("name",""),15,TEXT);name.setMaxLines(1);name.setEllipsize(android.text.TextUtils.TruncateAt.END);info.addView(name);
                String air=entry.optString("air_date");info.addView(text(entry.optInt("episode_count")+" 集 · "+(air.isEmpty()?"日期待定":air),12,MUTED));line.addView(info,new LinearLayout.LayoutParams(0,-2,1));
                String state=statusLabel(entry);if(state!=null)line.addView(text(state,12,ACCENT));
                if(!entry.optBoolean("in_library")){Button action=button("订阅",()->{subscriptionSeasonsDialog.dismiss();subscribe(item,number);});action.setContentDescription("订阅第 "+number+" 季");line.addView(action);}
                list.addView(line,new LinearLayout.LayoutParams(-1,dp(78)));
            }
            subscriptionSeasonsDialog=new AlertDialog.Builder(this).setView(panel).setNegativeButton("关闭",null).setPositiveButton("订阅全部缺失季",(dialog,which)->subscribeAllSeasons()).create();
            subscriptionSeasonsDialog.show();
            if(subscriptionSeasonsDialog.getWindow()!=null)subscriptionSeasonsDialog.getWindow().setLayout(Math.min(dp(720),getResources().getDisplayMetrics().widthPixels-dp(96)),Math.min(dp(420),getResources().getDisplayMetrics().heightPixels-dp(96)));
        });
    }
    private void subscribe(JSONObject item,Integer selectedSeason){
        if(item==null)return;
        final JSONObject entry=selectedSeason==null?null:findSeason(selectedSeason);
        new AlertDialog.Builder(this).setTitle("确认订阅").setMessage("订阅“"+EtknApi.title(item)+(selectedSeason==null?"":" · 第 "+selectedSeason+" 季")+"”？").setPositiveButton("订阅",(dialog,which)->{
            status.setText("正在提交订阅…");
            async(()->{try{
                return api.post("/api/tv/discover/subscribe",subscriptionBody(item,selectedSeason,entry));
            }catch(EtknApi.AuthException error){throw error;}catch(Exception error){return new JSONObject().put("_error",error.getMessage()==null?"订阅请求失败":error.getMessage());}},result->{
                status.setText("");
                if(result.has("_error")){new AlertDialog.Builder(this).setTitle("订阅失败").setMessage(result.optString("_error")).setPositiveButton("关闭",null).show();return;}
                String demand=result.optString("demand_id");
                markSubscribed(item,selectedSeason);
                new AlertDialog.Builder(this).setTitle("订阅已提交").setMessage("已写入统一需求"+(demand.isEmpty()?"":"（需求 #"+demand+"）")+"，服务端将按订阅配置自动获取资源，入库后会发送通知。").setPositiveButton("知道了",null).show();
            });
        }).setNegativeButton("取消",null).show();
    }
    private JSONObject subscriptionBody(JSONObject item,Integer number,JSONObject entry)throws JSONException{
        String poster=entry==null?"":entry.optString("poster_path");if(poster.isEmpty())poster=item.optString("poster_path");
        String date=entry==null?item.optString("release_date"):entry.optString("air_date");if(date.isEmpty()&&number!=null)date=item.optString("first_air_date");
        JSONObject body=new JSONObject().put("tmdb_id",item.optString("id")).put("name",EtknApi.title(item)+(number==null?"":" 第 "+number+" 季")).put("entity_type",number==null?"movie":"season").put("poster_path",poster).put("release_date",date).put("first_air_date",item.optString("first_air_date")).put("priority",50);
        if(number!=null)body.put("season_number",number);return body;
    }
    private void markSubscribed(JSONObject item,Integer seasonNumber){
        if(seasonNumber==null)setString(item,"subscription_status","WANTED");
        else{
            JSONObject entry=findSeason(seasonNumber);
            if(entry!=null)setString(entry,"subscription_status","WANTED");
        }
        refreshRibbon(DiscoverySearch.key(item));
        showDetail(item,null);
    }
    private void subscribeAllSeasons(){
        if(seasonList==null){new AlertDialog.Builder(this).setTitle("季度尚未加载完成").setMessage("请稍候再试。").setPositiveButton("关闭",null).show();return;}
        final List<JSONObject> missing=new ArrayList<>();
        for(int i=0;i<seasonList.length();i++){
            JSONObject entry=seasonList.optJSONObject(i);if(entry==null)continue;
            int number=entry.optInt("season_number");if(number<=0)continue;
            if(entry.optBoolean("in_library"))continue;
            String state=entry.optString("subscription_status","NONE");if("SUBSCRIBED".equals(state)||"WANTED".equals(state))continue;
            missing.add(entry);
        }
        if(missing.isEmpty()){new AlertDialog.Builder(this).setTitle("无需订阅").setMessage("所有季度均已入库或订阅。").setPositiveButton("关闭",null).show();return;}
        final JSONObject item=selected;
        new AlertDialog.Builder(this).setTitle("订阅全部缺失季").setMessage("将按季度写入 "+missing.size()+" 条统一需求，服务端将按订阅配置自动获取资源。").setPositiveButton("订阅",(dialog,which)->{
            status.setText("正在提交订阅…");
            async(()->{
                int done=0;String failure="";
                for(JSONObject entry:missing){
                    try{
                        api.post("/api/tv/discover/subscribe",subscriptionBody(item,entry.optInt("season_number"),entry));done++;
                    }catch(EtknApi.AuthException error){throw error;}
                    catch(Exception error){failure=error.getMessage()==null?"订阅请求失败":error.getMessage();break;}
                }
                return new JSONObject().put("done",done).put("failure",failure);
            },result->{
                status.setText("");
                for(int i=0;i<result.optInt("done",0);i++)setString(missing.get(i),"subscription_status","WANTED");
                if(result.optString("failure").isEmpty()){
                    setString(item,"subscription_status","WANTED");refreshRibbon(DiscoverySearch.key(item));
                    showDetail(item,null);
                    new AlertDialog.Builder(this).setTitle("订阅已提交").setMessage("已按季度写入 "+result.optInt("done",0)+" 条统一需求。").setPositiveButton("知道了",null).show();
                }else{
                    new AlertDialog.Builder(this).setTitle("订阅失败").setMessage(result.optString("failure")+"（已完成 "+result.optInt("done",0)+" 条）").setPositiveButton("关闭",null).show();
                }
            });
        }).setNegativeButton("取消",null).show();
    }
    private void openLibrary(JSONObject item){
        String id=item.optString("media_item_id");
        if(!id.isEmpty()){startActivity(new Intent(this,DetailActivity.class).putExtra("id",id));return;}
        libraryMatches();
    }
    private void libraryMatches(){
        final JSONObject item=selected;if(item==null)return;
        int request=++revision;
        status.setText("正在查询片库…");
        async(()->api.get(api.userPath()+"/Items?Recursive=true&IncludeItemTypes=Movie,Series&Limit=60&Fields=ProviderIds&SearchTerm="+EtknApi.encode(EtknApi.title(item))),result->{
            if(request!=revision)return;
            content.removeAllViews();
            GridLayout grid=new GridLayout(this);
            watchGridColumns(grid,132,6,72);
            content.addView(grid);
            int found=0;
            for(JSONObject media:EtknApi.rows(result)){
                JSONObject ids=media.optJSONObject("ProviderIds");
                if(ids!=null&&item.optString("id").equals(ids.optString("Tmdb"))){posterCard(grid,media,()->detail(media),"total");found++;}
            }
            status.setText(found>0?"已入库，选择影片观看。":"尚未查到入库影片，可稍后刷新。");
            content.addView(button("刷新入库状态",this::libraryMatches));
        });
    }

    // ---------- 资源搜索 ----------
    private void showCloud(){
        int request=++revision;
        final JSONObject item=selected;final Integer wantedSeason=season;
        if(item==null)return;
        content.removeAllViews();detailOverview=null;
        content.setPadding(0,0,0,0);content.setBackground(null);screenScroll.setPadding(dp(32),dp(24),dp(32),dp(40));screenScroll.setClipToPadding(true);screenScroll.scrollTo(0,0);
        content.addView(text(EtknApi.title(item)+(wantedSeason==null?"":" · 第 "+wantedSeason+" 季"),24,TEXT));
        LinearLayout sources=row();cloudAreas.clear();cloudCounts.clear();cloudSourceButtons.clear();
        ptAllRows.clear();ptSiteFilter="";ptResFilter="";ptSortMode="recommended";ptDisabledReason="";
        ptFreeOnly=false;ptCompleteOnly=false;ptShowRejected=false;ptPageLimit=20;ptListContainer=null;ptCounterView=null;
        for(String provider:new String[]{"all","shared_pool","re0","channel","pt"}){Button choice=button(cloudSourceLabel(provider),()->{cloudSource=provider;updateCloudSources();});cloudSourceButtons.put(provider,choice);sources.addView(choice);}content.addView(sources);
        cloudResults=column();content.addView(cloudResults);
        status.setText("正在搜索共享池、re0、频道和 PT…");
        String tmdb=EtknApi.encode(item.optString("id")),title=EtknApi.encode(EtknApi.title(item)),type=mediaTypeOf(item,kind);
        ptCurrentItem=item;ptCurrentSeason=wantedSeason;ptCurrentType=type;
        String[] providers={"shared_pool","re0","channel","pt"};
        String[] paths={
            "/api/tv/discover/shared-resources?tmdb_id="+tmdb+"&item_type="+(wantedSeason==null?type:"season")+"&q="+title+"&limit=100",
            "/api/tv/discover/re0-resources?tmdb_id="+tmdb+"&media_type="+type+"&require_complete=false"+(wantedSeason==null?"":"&season="+wantedSeason),
            "/api/tv/discover/channel-resources?tmdb_id="+tmdb+"&media_type="+type+"&q="+title+"&year="+EtknApi.encode(yearOf(item))+(wantedSeason==null?"":"&season_number="+wantedSeason),
            "/api/tv/discover/pt-resources?tmdb_id="+tmdb+"&media_type="+type+"&q="+title+"&year="+EtknApi.encode(yearOf(item))+(wantedSeason==null?"":"&season="+wantedSeason)};
        int[] pending={providers.length};
        for(int i=0;i<providers.length;i++){
            final String provider=providers[i],path=paths[i];
            LinearLayout area=column();cloudResults.addView(area);cloudAreas.put(provider,area);
            LinearLayout head=row();head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(text(cloudSourceLabel(provider),17,ACCENT));
            TextView sourceStatus=text("搜索中…",12,MUTED);
            LinearLayout.LayoutParams statusBounds=new LinearLayout.LayoutParams(-2,-2);statusBounds.leftMargin=dp(12);
            head.addView(sourceStatus,statusBounds);
            area.addView(head);
            if(provider.equals("pt")){
                ptCounterView=sourceStatus;
                ptListContainer=column();
                area.addView(ptListContainer);
            }
            final LinearLayout target=area;final TextView counter=sourceStatus;
            IO.execute(()->{
                try{
                    JSONObject payload=api.get(path);
                    if(provider.equals("pt")&&payload.has("enabled")&&!payload.optBoolean("enabled",true)){
                        final String reason=payload.optString("reason","未启用内置 PT");
                        runOnUiThread(()->{
                            if(isFinishing()||isDestroyed()||request!=revision)return;
                            ptDisabledReason=reason;
                            counter.setText(reason);
                            cloudCounts.put("pt",0);updateCloudSources();
                            if(--pending[0]==0)status.setText("搜索完成，选择资源版本并确认获取。");
                        });
                        return;
                    }
                    List<CloudResources.Resource> rows=CloudResources.parse(provider,payload,wantedSeason);
                    runOnUiThread(()->{
                        if(isFinishing()||isDestroyed()||request!=revision)return;
                        if(provider.equals("pt")){
                            ptAllRows.clear();ptAllRows.addAll(rows);
                            int passedCount=0;for(CloudResources.Resource r:rows)if(CloudResources.ptPassed(r))passedCount++;
                            cloudCounts.put("pt",passedCount);
                            updateCloudSources();
                        }else{
                            counter.setText(rows.isEmpty()?"暂无匹配资源":rows.size()+" 个版本");
                            if(provider.equals("shared_pool")&&type.equals("tv"))sharedSeasonCards(target,rows,item,wantedSeason,type);
                            else for(CloudResources.Resource row:rows)resourceCard(target,row,item,wantedSeason,type);
                            cloudCounts.put(provider,rows.size());updateCloudSources();
                        }
                        if(--pending[0]==0)status.setText("搜索完成，选择资源版本并确认获取。");
                    });
                }catch(Exception error){
                    runOnUiThread(()->{
                        if(isFinishing()||isDestroyed()||request!=revision)return;
                        counter.setText(error instanceof EtknApi.AuthException?"登录已失效":(error.getMessage()==null?"搜索失败":error.getMessage()));
                        if(--pending[0]==0)status.setText("搜索完成，部分来源暂不可用。");
                    });
                }
            });
        }
        updateCloudSources();cloudSourceButtons.get(cloudSource).requestFocus();
    }
    private String cloudSourceLabel(String source){return source.equals("all")?"全部":source.equals("shared_pool")?"共享池":source.equals("re0")?"re0":source.equals("pt")?"PT":"频道";}
    private void updateCloudSources(){
        int total=0;for(int count:cloudCounts.values())total+=count;
        for(Map.Entry<String,Button> entry:cloudSourceButtons.entrySet()){String source=entry.getKey();entry.getValue().setText((cloudSource.equals(source)?"✓ ":"")+cloudSourceLabel(source)+" "+(source.equals("all")?total:cloudCounts.getOrDefault(source,0)));}
        for(Map.Entry<String,LinearLayout> entry:cloudAreas.entrySet())entry.getValue().setVisibility(cloudSource.equals("all")||cloudSource.equals(entry.getKey())?View.VISIBLE:View.GONE);
        if(ptListContainer!=null&&(!ptAllRows.isEmpty()||!ptDisabledReason.isEmpty()))renderPTSection();
    }
    private String ptSortLabel(){
        for(String[] entry:PT_SORTS)if(entry[1].equals(ptSortMode))return entry[0];
        return PT_SORTS[0][0];
    }
    private void renderPTSection(){
        if(ptListContainer==null)return;
        ptListContainer.removeAllViews();
        if(!ptDisabledReason.isEmpty()&&ptAllRows.isEmpty()){
            if(ptCounterView!=null)ptCounterView.setText(ptDisabledReason);
            return;
        }
        int totalPassed=0,totalRejected=0,freeCount=0,completeCount=0,count4k=0,count1080=0;
        for(CloudResources.Resource r:ptAllRows){
            boolean passed=CloudResources.ptPassed(r);
            if(passed)totalPassed++;else totalRejected++;
            if(ptShowRejected||passed){
                if(CloudResources.ptIsFree(r))freeCount++;
                if(CloudResources.ptIsCompleteSeason(r))completeCount++;
                String bucket=CloudResources.ptResolutionBucket(r);
                if("4K".equals(bucket))count4k++;else if("1080p".equals(bucket))count1080++;
            }
        }
        if(ptAllRows.isEmpty()){
            if(ptCounterView!=null)ptCounterView.setText("暂无匹配种子");
            return;
        }
        if(cloudSource.equals("pt")){
            // TV 端专属 PT 遥控快捷筛选排序栏（单行横向滚动，免键盘输入）
            HorizontalScrollView barScroll=new HorizontalScrollView(this);barScroll.setHorizontalScrollBarEnabled(false);barScroll.setClipToPadding(false);
            LinearLayout bar=row();bar.setPadding(0,dp(6),0,dp(4));
            if(count4k>0&&count1080>0){
                String resLabel=ptResFilter.isEmpty()?"画质：全部":"✓ 画质："+ptResFilter;
                Button resBtn=button(resLabel,()->{
                    ptResFilter=ptResFilter.isEmpty()?"4K":(ptResFilter.equals("4K")?"1080p":"");
                    ptPageLimit=20;renderPTSection();
                });
                bar.addView(resBtn);
            }
            if(freeCount>0||ptFreeOnly){
                Button freeBtn=button((ptFreeOnly?"✓ ":"")+"仅免费 ("+freeCount+")",()->{ptFreeOnly=!ptFreeOnly;ptPageLimit=20;renderPTSection();});
                bar.addView(freeBtn);
            }
            if("tv".equals(ptCurrentType)&&(completeCount>0||ptCompleteOnly)){
                Button completeBtn=button((ptCompleteOnly?"✓ ":"")+"仅完结季 ("+completeCount+")",()->{ptCompleteOnly=!ptCompleteOnly;ptPageLimit=20;renderPTSection();});
                bar.addView(completeBtn);
            }
            Button sortBtn=button("排序："+ptSortLabel(),this::choosePTSort);
            bar.addView(sortBtn);
            Map<String,Integer> siteCounts=CloudResources.ptSiteCounts(ptAllRows,ptShowRejected);
            if(siteCounts.size()>1||!ptSiteFilter.isEmpty()){
                String siteLabel=ptSiteFilter.isEmpty()?"站点：全部 ("+siteCounts.size()+")":"✓ 站点："+CloudResources.ptSiteName(ptAllRows,ptSiteFilter);
                Button siteBtn=button(siteLabel,()->choosePTSite(siteCounts));
                bar.addView(siteBtn);
            }
            if(totalRejected>0){
                Button rejBtn=button((ptShowRejected?"✓ ":"")+"含被过滤 ("+totalRejected+")",()->{ptShowRejected=!ptShowRejected;ptPageLimit=20;renderPTSection();});
                bar.addView(rejBtn);
            }
            barScroll.addView(bar);
            ptListContainer.addView(barScroll,new LinearLayout.LayoutParams(-1,-2));

            List<CloudResources.Resource> filtered=CloudResources.sortPT(
                CloudResources.filterPT(ptAllRows,ptSiteFilter,ptResFilter,ptFreeOnly,ptCompleteOnly,ptShowRejected),
                ptSortMode);
            if(ptCounterView!=null){
                ptCounterView.setText(filtered.size()+" 条匹配"+(totalRejected>0?"（规则过滤 "+totalRejected+" 条）":""));
            }
            if(filtered.isEmpty()){
                ptListContainer.addView(text("当前筛选条件下暂无匹配种子，可重置筛选或开启「含被过滤」。",13,MUTED));
                Button reset=button("重置 PT 筛选",()->{ptSiteFilter="";ptResFilter="";ptFreeOnly=false;ptCompleteOnly=false;ptPageLimit=20;renderPTSection();});
                LinearLayout.LayoutParams rb=new LinearLayout.LayoutParams(-2,-2);rb.topMargin=dp(8);
                ptListContainer.addView(reset,rb);
                return;
            }
            int shown=Math.min(filtered.size(),ptPageLimit);
            for(int i=0;i<shown;i++)ptResourceCard(ptListContainer,filtered.get(i),ptCurrentItem,ptCurrentSeason,ptCurrentType);
            if(filtered.size()>shown){
                Button more=button("加载更多 PT 种子（剩余 "+(filtered.size()-shown)+" 条）",()->{ptPageLimit+=20;renderPTSection();});
                LinearLayout.LayoutParams mb=new LinearLayout.LayoutParams(-2,-2);mb.topMargin=dp(10);
                ptListContainer.addView(more,mb);
            }
            return;
        }
        // 「全部」视图下只预览前 6 条最佳推荐种子，避免长列表淹没遥控器浏览
        List<CloudResources.Resource> recommended=CloudResources.sortPT(CloudResources.filterPT(ptAllRows,"","",false,false,false),"recommended");
        if(ptCounterView!=null){
            ptCounterView.setText(totalPassed+" 条推荐"+(totalRejected>0?" · 过滤 "+totalRejected+" 条":""));
        }
        if(recommended.isEmpty()){
            ptListContainer.addView(text("暂无通过筛选规则的推荐种子"+(totalRejected>0?"（有 "+totalRejected+" 条被规则过滤，可切到 PT 标签查看）":""),13,MUTED));
            if(totalRejected>0){
                Button jump=button("进入 PT 专区查看被过滤种子 →",()->{ptShowRejected=true;cloudSource="pt";updateCloudSources();if(cloudSourceButtons.get("pt")!=null)cloudSourceButtons.get("pt").requestFocus();});
                LinearLayout.LayoutParams jb=new LinearLayout.LayoutParams(-2,-2);jb.topMargin=dp(8);
                ptListContainer.addView(jump,jb);
            }
            return;
        }
        int previewLimit=Math.min(6,recommended.size());
        for(int i=0;i<previewLimit;i++)ptResourceCard(ptListContainer,recommended.get(i),ptCurrentItem,ptCurrentSeason,ptCurrentType);
        if(recommended.size()>previewLimit||totalRejected>0||CloudResources.ptSiteCounts(ptAllRows,false).size()>1){
            Button jump=button("进入 PT 专区查看全部 "+recommended.size()+" 条并筛选 →",()->{cloudSource="pt";updateCloudSources();if(cloudSourceButtons.get("pt")!=null)cloudSourceButtons.get("pt").requestFocus();});
            LinearLayout.LayoutParams jb=new LinearLayout.LayoutParams(-2,-2);jb.topMargin=dp(10);
            ptListContainer.addView(jump,jb);
        }
    }
    private void choosePTSort(){
        String[] labels=new String[PT_SORTS.length];int current=0;
        for(int i=0;i<PT_SORTS.length;i++){labels[i]=PT_SORTS[i][0];if(PT_SORTS[i][1].equals(ptSortMode))current=i;}
        new AlertDialog.Builder(this).setTitle("PT 排序方式").setSingleChoiceItems(labels,current,(dialog,which)->{dialog.dismiss();ptSortMode=PT_SORTS[which][1];ptPageLimit=20;renderPTSection();}).setNegativeButton("取消",null).show();
    }
    private void choosePTSite(Map<String,Integer> siteCounts){
        final List<String> keys=new ArrayList<>(),labels=new ArrayList<>();
        keys.add("");labels.add("全部站点 ("+ptAllRows.size()+")");
        for(Map.Entry<String,Integer> entry:siteCounts.entrySet()){
            keys.add(entry.getKey());
            labels.add(CloudResources.ptSiteName(ptAllRows,entry.getKey())+" ("+entry.getValue()+")");
        }
        int current=Math.max(0,keys.indexOf(ptSiteFilter));
        new AlertDialog.Builder(this).setTitle("筛选 PT 站点").setSingleChoiceItems(labels.toArray(new String[0]),current,(dialog,which)->{dialog.dismiss();ptSiteFilter=keys.get(which);ptPageLimit=20;renderPTSection();}).setNegativeButton("取消",null).show();
    }
    private void ptResourceCard(LinearLayout area,CloudResources.Resource row,JSONObject item,Integer wantedSeason,String type){
        LinearLayout card=column();card.setFocusable(true);card.setClickable(true);card.setBackground(focusBackground());
        card.setPadding(dp(16),dp(10),dp(16),dp(12));
        if(!CloudResources.ptPassed(row))card.setAlpha(0.74f);
        // 首行：中文副标题优先 + 右侧高对比关键指标（洗版/Free/H&R/做种/大小）
        LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);
        TextView headline=text(CloudResources.ptHeadline(row),15,TEXT);headline.setTypeface(null,Typeface.BOLD);headline.setMaxLines(1);headline.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(headline,new LinearLayout.LayoutParams(0,-2,1));
        for(CloudResources.Chip kpi:CloudResources.ptKpiChips(row)){
            TextView view=chipView(kpi.text,toneColor(kpi.tone),Color.WHITE);
            LinearLayout.LayoutParams kb=new LinearLayout.LayoutParams(-2,dp(24));kb.leftMargin=dp(6);
            line.addView(view,kb);
        }
        card.addView(line);
        // 次行：结构化规格标签（站点/季集/分辨率/HDR/来源/编码/中字国语/制作组）
        LinearLayout chips=row();chips.setPadding(0,dp(5),0,0);
        for(CloudResources.Chip chip:CloudResources.chips(row)){
            TextView view=chipView(chip.text,toneColor(chip.tone),Color.WHITE);
            LinearLayout.LayoutParams cb=new LinearLayout.LayoutParams(-2,dp(24));cb.rightMargin=dp(6);
            chips.addView(view,cb);
        }
        card.addView(chips,new LinearLayout.LayoutParams(-1,-2));
        // 第三行：原始英文种子名或洗版命中说明
        String secondary=CloudResources.ptSecondaryTitle(row);
        if(!secondary.isEmpty()){
            TextView sub=text(secondary,12,MUTED);sub.setMaxLines(1);sub.setEllipsize(android.text.TextUtils.TruncateAt.END);sub.setPadding(0,dp(4),0,0);
            card.addView(sub,new LinearLayout.LayoutParams(-1,-2));
        }
        if(!CloudResources.ptPassed(row)){
            String reject=row.source.optString("reject_reason").trim();
            if(!reject.isEmpty()){
                TextView rej=text("已过滤："+reject,12,Color.rgb(235,130,130));rej.setMaxLines(1);rej.setEllipsize(android.text.TextUtils.TruncateAt.END);rej.setPadding(0,dp(3),0,0);
                card.addView(rej,new LinearLayout.LayoutParams(-1,-2));
            }
        }
        card.setOnClickListener(v->confirmAcquire(row,card,item,wantedSeason,type));
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,-2);bounds.topMargin=dp(8);
        area.addView(card,bounds);
    }
    private void sharedSeasonCards(LinearLayout area,List<CloudResources.Resource> rows,JSONObject item,Integer wantedSeason,String type){
        Map<Integer,List<CloudResources.Resource>> seasons=new TreeMap<>(Comparator.nullsLast(Comparator.naturalOrder()));
        for(CloudResources.Resource row:rows)seasons.computeIfAbsent(CloudResources.season(row.source),key->new ArrayList<>()).add(row);
        for(Map.Entry<Integer,List<CloudResources.Resource>> entry:seasons.entrySet()){
            Integer number=entry.getKey();
            LinearLayout group=column();group.setPadding(dp(12),dp(8),dp(12),dp(12));group.setBackground(shape(PANEL,0));
            LinearLayout heading=row();heading.setGravity(Gravity.CENTER_VERTICAL);
            TextView name=text(EtknApi.title(item)+" · "+(number==null?"未标注季":number==0?"特别篇":"第 "+number+" 季"),16,TEXT);name.setTypeface(null,Typeface.BOLD);
            heading.addView(name,new LinearLayout.LayoutParams(0,-2,1));heading.addView(text(entry.getValue().size()+" 个版本",12,MUTED));group.addView(heading);
            for(CloudResources.Resource row:entry.getValue())resourceCard(group,row,item,wantedSeason,type);
            LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,-2);bounds.topMargin=dp(12);area.addView(group,bounds);
        }
    }
    private void resourceCard(LinearLayout area,CloudResources.Resource row,JSONObject item,Integer wantedSeason,String type){
        LinearLayout card=column();card.setFocusable(true);card.setClickable(true);card.setBackground(focusBackground());
        card.setPadding(dp(16),dp(10),dp(16),dp(12));
        LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text(EtknApi.title(row.source),15,TEXT);title.setTypeface(null,Typeface.BOLD);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        String version=CloudResources.versionLabel(row);
        if(!version.isEmpty())line.addView(chipView(version,Color.rgb(55,71,90),Color.WHITE));
        String transfer=CloudResources.transferLabel(row);
        if(!transfer.isEmpty())line.addView(chipView(transfer,transfer.equals("可转存")?Color.rgb(38,95,155):Color.rgb(30,111,63),Color.WHITE));
        card.addView(line);
        LinearLayout chips=row();chips.setPadding(0,dp(4),0,0);
        for(CloudResources.Chip chip:CloudResources.chips(row)){
            TextView view=chipView(chip.text,toneColor(chip.tone),Color.WHITE);
            LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-2,dp(24));bounds.rightMargin=dp(6);
            chips.addView(view,bounds);
        }
        card.addView(chips,new LinearLayout.LayoutParams(-1,-2));
        String remark=row.source.isNull("remark")?"":row.source.optString("remark").trim();
        if(!row.provider.equals("shared_pool")&&!remark.isEmpty())card.addView(text(remark,12,MUTED),new LinearLayout.LayoutParams(-1,-2));
        card.setOnClickListener(v->confirmAcquire(row,card,item,wantedSeason,type));
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,-2);bounds.topMargin=dp(8);
        area.addView(card,bounds);
    }
    private static int toneColor(String tone){
        switch(tone==null?"":tone){
            case "success":return Color.rgb(30,111,63);
            case "warning":return Color.rgb(143,101,33);
            case "danger":return Color.rgb(176,52,52);
            case "info":return Color.rgb(38,95,155);
            default:return Color.rgb(55,71,90);
        }
    }
    private void confirmAcquire(CloudResources.Resource row,final View card,JSONObject item,Integer wantedSeason,String type){
        if(row.provider.equals("pt")){
            new AlertDialog.Builder(this).setTitle("确认推送 PT 下载").setMessage(CloudResources.ptConfirmMessage(row)).setPositiveButton("推送下载",(dialog,which)->{
                status.setText("正在推送 PT 种子到下载器…");
                async(()->{try{
                    return api.post("/api/tv/discover/pt-resources/acquire",CloudResources.ptAcquirePayload(row,item,wantedSeason,type));
                }catch(EtknApi.AuthException error){throw error;}catch(Exception error){return new JSONObject().put("_error",error.getMessage());}},result->{
                    status.setText("");
                    if(result.has("_error")){new AlertDialog.Builder(this).setTitle("PT 推送失败").setMessage(result.optString("_error")).setPositiveButton("关闭",null).show();return;}
                    markAcquired(card,"已推送");
                    String dl=result.optString("downloader").trim();
                    String msg=(dl.isEmpty()?"已推送至默认下载器":"已推送至下载器「"+dl+"」")+"，下载完成后将自动整理并入库。";
                    new AlertDialog.Builder(this).setTitle("PT 下载任务已提交").setMessage(msg).setPositiveButton("刷新入库状态",(dialog2,which2)->libraryMatches()).setNegativeButton("关闭",null).show();
                });
            }).setNegativeButton("取消",null).show();
            return;
        }
        String label=CloudResources.label(row,row.source.optInt("_version_index",1)-1);
        new AlertDialog.Builder(this).setTitle("确认获取此版本").setMessage(label+"\n\n将按 ETKN 配置转存或获取并入库；可能消耗服务端资源积分。").setPositiveButton("确认获取",(dialog,which)->{
            status.setText("正在提交获取任务…");
            String watch="?TmdbId="+EtknApi.encode(item.optString("id"))+"&MediaType="+(type.equals("movie")?"movie":"series")+(wantedSeason==null?"":"&SeasonNumber="+wantedSeason);
            async(()->{try{
                if(row.provider.equals("shared_pool"))return api.post("/api/tv/discover/shared-resources/acquire"+watch,new JSONObject().put("source",CloudResources.sharedSource(row.source)));
                if(row.provider.equals("channel"))return api.post("/api/tv/discover/channel-resources/acquire"+watch,new JSONObject().put("resource",row.source));
                JSONObject body=new JSONObject().put("slug",row.source.optString("slug",row.source.optString("id"))).put("title",EtknApi.title(item)).put("tmdb_id",item.optString("id")).put("media_type",type);
                if(wantedSeason!=null)body.put("season_number",wantedSeason);
                return api.post("/api/tv/discover/re0-resources/acquire"+watch,body);
            }catch(EtknApi.AuthException error){throw error;}catch(Exception error){return new JSONObject().put("_error",error.getMessage());}},result->{
                status.setText("");
                if(result.has("_error")){new AlertDialog.Builder(this).setTitle("获取提交失败").setMessage(result.optString("_error")).setPositiveButton("关闭",null).show();return;}
                long runId=result.optLong("workflow_run_id",0);
                AcquireTracker.track(this,runId,EtknApi.title(item));
                markAcquired(card,"已提交");
                new AlertDialog.Builder(this).setTitle("获取任务已提交").setMessage((runId>0?"任务 #"+runId+" 已创建，":"获取任务已创建，")+"入库完成后会提醒已入库、洗版成功或"+("tv".equals(type)?"已更新":"新增版本")+"；获取失败也会收到通知。").setPositiveButton("刷新入库状态",(dialog2,which2)->libraryMatches()).setNegativeButton("关闭",null).show();
            });
        }).setNegativeButton("取消",null).show();
    }
    private void markAcquired(View card,String label){
        if(!(card instanceof LinearLayout))return;
        LinearLayout layout=(LinearLayout)card;
        if(layout.getChildCount()<2||!(layout.getChildAt(1) instanceof LinearLayout))return;
        LinearLayout chips=(LinearLayout)layout.getChildAt(1);
        TextView mark=chipView(label,Color.rgb(30,111,63),Color.WHITE);
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-2,dp(24));bounds.leftMargin=dp(6);
        chips.addView(mark,bounds);
    }

    // ---------- 筛选 ----------
    private void openFilters(){
        filterSummaries.clear();filterTiles.clear();
        LinearLayout panel=column();panel.setPadding(dp(22),dp(18),dp(22),dp(14));panel.setBackground(shape(INK,0));
        TextView heading=text("筛选影视",21,TEXT);heading.setTypeface(null,Typeface.BOLD);panel.addView(heading);
        panel.addView(text("多项条件可一起选择，完成后统一确认",12,MUTED));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setClipToPadding(false);
        LinearLayout tiles=column();tiles.setClipChildren(false);tiles.setClipToPadding(false);
        addFilterTileRow(tiles,"sort","排序",this::chooseSort,"genres","风格",this::chooseGenres);
        addFilterTileRow(tiles,"country","地区",this::chooseCountry,"language","语言",this::chooseLanguage);
        addFilterTileRow(tiles,"era","年代",this::chooseEra,"vote","最低评分",this::chooseVote);
        addFilterTileRow(tiles,"rating","分级",this::chooseRating,"studio",kind.equals("movie")?"制作公司":"播出平台",this::chooseStudios);
        addFilterTileRow(tiles,"keyword","关键词",this::chooseKeywords,"hide","隐藏已入库",this::toggleHide);
        scroll.addView(tiles);panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout footer=row();footer.setGravity(Gravity.CENTER_VERTICAL);footer.setPadding(0,dp(10),0,0);
        Button reset=button("重置全部",this::resetFilters);footer.addView(reset);
        View spacer=new View(this);footer.addView(spacer,new LinearLayout.LayoutParams(0,1,1));
        Button close=button("关闭",()->filterDialog.dismiss());footer.addView(close);
        filterConfirmButton=button("确认筛选",this::commitFilterSelection);LinearLayout.LayoutParams confirmBounds=new LinearLayout.LayoutParams(-2,-2);confirmBounds.leftMargin=dp(10);footer.addView(filterConfirmButton,confirmBounds);
        panel.addView(footer);
        refreshFilterPanel();
        filterDialog=new AlertDialog.Builder(this).setView(panel).create();filterDialog.show();
        int width=Math.min(dp(760),dp(Math.max(320,getResources().getConfiguration().screenWidthDp-64)));
        int height=Math.min(dp(640),dp(Math.max(360,getResources().getConfiguration().screenHeightDp-64)));
        if(filterDialog.getWindow()!=null)filterDialog.getWindow().setLayout(width,height);
        View first=filterTiles.get("sort");if(first!=null)first.requestFocus();
    }
    private void addFilterTileRow(LinearLayout list,String leftKey,String leftTitle,Runnable leftAction,String rightKey,String rightTitle,Runnable rightAction){
        LinearLayout line=row();line.setClipChildren(false);line.setClipToPadding(false);
        addFilterTile(line,leftKey,leftTitle,leftAction);addFilterTile(line,rightKey,rightTitle,rightAction);
        list.addView(line,new LinearLayout.LayoutParams(-1,dp(70)));
    }
    private void addFilterTile(LinearLayout line,String key,String title,Runnable action){
        LinearLayout tile=column();tile.setGravity(Gravity.CENTER_VERTICAL);tile.setPadding(dp(14),dp(7),dp(12),dp(7));tile.setBackground(focusBackground());tile.setFocusable(true);tile.setClickable(true);
        TextView heading=text(title,14,TEXT);heading.setTypeface(null,Typeface.BOLD);heading.setPadding(0,0,0,dp(2));tile.addView(heading);
        TextView summary=text("",11,MUTED);summary.setSingleLine(true);summary.setEllipsize(android.text.TextUtils.TruncateAt.END);summary.setPadding(0,0,0,0);tile.addView(summary);filterSummaries.put(key,summary);filterTiles.put(key,tile);
        tile.setOnClickListener(view->action.run());
        boolean enabled=query.trim().isEmpty()||key.equals("hide");tile.setEnabled(enabled);tile.setAlpha(enabled?1f:.48f);
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(0,-1,1);bounds.setMargins(dp(4),dp(4),dp(4),dp(4));line.addView(tile,bounds);
    }
    private void refreshFilterPanel(){
        setFilterSummary("sort",sortLabel());setFilterSummary("genres",genreFilterLabel());
        setFilterSummary("country",countryLabel.isEmpty()?"全部":countryLabel);setFilterSummary("language",languageLabel.isEmpty()?"全部":languageLabel);
        setFilterSummary("era",ERA_LABELS[eraIndex]);setFilterSummary("vote",voteLabel());setFilterSummary("rating",ratingLabel.isEmpty()?"全部":ratingLabel);
        setFilterSummary("studio",selectionLabel(studioFilters));setFilterSummary("keyword",selectionLabel(keywordFilters));
        setFilterSummary("hide",hideInLibrary?"开启":"关闭");
        if(filterConfirmButton!=null){filterConfirmButton.setEnabled(hasPendingFilters());filterConfirmButton.setAlpha(hasPendingFilters()?1f:.48f);}
        for(Map.Entry<String,View> entry:filterTiles.entrySet()){
            boolean enabled=query.trim().isEmpty()||entry.getKey().equals("hide");entry.getValue().setEnabled(enabled);entry.getValue().setAlpha(enabled?1f:.48f);
        }
    }
    private void setFilterSummary(String key,String value){TextView view=filterSummaries.get(key);if(view!=null)view.setText(value);}
    private String selectionLabel(Map<String,String> selected){return selected.isEmpty()?"全部":String.join("、",selected.values());}
    private boolean hasPendingFilters(){return appliedFilterPayload==null||!query.equals(appliedQuery)||!filterPayload().toString().equals(appliedFilterPayload.toString());}
    private void filterChanged(String key){refreshFilterPanel();View tile=filterTiles.get(key);if(tile!=null)tile.post(tile::requestFocus);}
    private void commitFilterSelection(){
        appliedFilterPayload=filterPayload();appliedQuery=query;
        AlertDialog dialog=filterDialog;filterDialog=null;if(dialog!=null&&dialog.isShowing())dialog.dismiss();
        browse();
    }
    private String sortLabel(){for(String[] entry:SORTS)if(entry[1].equals(sortKey))return entry[0];return SORTS[0][0];}
    private String genreFilterLabel(){
        if(!includeGenres.isEmpty())return "含 "+String.join("、",includeGenres.values());
        if(!excludeGenres.isEmpty())return "排 "+String.join("、",excludeGenres.values());
        return "全部";
    }
    private String voteLabel(){return minVote==null?"全部":minVote+" 分以上";}
    private String filterSummary(){
        List<String> parts=new ArrayList<>();
        if(!query.isEmpty())parts.add("搜索“"+query+"”");
        if(!sortKey.equals("popularity.desc"))parts.add(sortLabel());
        if(!includeGenres.isEmpty())parts.add("含"+includeGenres.size()+"个风格");
        if(!excludeGenres.isEmpty())parts.add("排"+excludeGenres.size()+"个风格");
        if(!countryLabel.isEmpty())parts.add(countryLabel);
        if(!languageLabel.isEmpty())parts.add(languageLabel);
        if(eraIndex>0)parts.add(ERA_LABELS[eraIndex]);
        if(minVote!=null)parts.add(minVote+"分+");
        if(!ratingLabel.isEmpty())parts.add("分级"+ratingLabel);
        if(hideInLibrary)parts.add("隐藏已入库");
        return String.join(" · ",parts);
    }
    private void chooseSort(){
        String[] labels=new String[SORTS.length];int selected=0;
        for(int i=0;i<SORTS.length;i++){labels[i]=SORTS[i][0];if(SORTS[i][1].equals(sortKey))selected=i;}
        new AlertDialog.Builder(this).setTitle("排序").setSingleChoiceItems(labels,selected,(dialog,which)->{dialog.dismiss();sortKey=SORTS[which][1];filterChanged("sort");}).setNegativeButton("取消",null).show();
    }
    private void chooseGenres(){
        JSONObject options=optionsCache.get(kind);
        JSONArray genres=options==null?null:options.optJSONArray("genres");
        if(genres==null||genres.length()==0){new AlertDialog.Builder(this).setTitle("风格").setMessage("风格选项尚未加载完成，请稍后再试。").setPositiveButton("关闭",null).show();return;}
        new AlertDialog.Builder(this).setTitle("风格筛选").setItems(new String[]{"包含所选风格","排除所选风格","清除风格筛选"},(dialog,which)->{
            if(which==2){includeGenres.clear();excludeGenres.clear();filterChanged("genres");return;}
            final boolean include=which==0;
            final Map<String,String> selected=include?includeGenres:excludeGenres;
            chooseMultiOptions(include?"包含风格（可多选）":"排除风格（可多选）",genres,selected,()->(include?excludeGenres:includeGenres).clear(),"genres");
        }).setNegativeButton("取消",null).show();
    }
    private void chooseKeywords(){
        JSONObject options=optionsCache.get(kind);JSONArray values=options==null?null:options.optJSONArray("keywords");
        if(values==null||values.length()==0){new AlertDialog.Builder(this).setTitle("关键词").setMessage("关键词选项尚未加载完成，请稍后再试。").setPositiveButton("关闭",null).show();return;}
        chooseMultiOptions("关键词（可多选）",values,keywordFilters,()->{},"keyword");
    }
    private void chooseStudios(){
        JSONObject options=optionsCache.get(kind);JSONArray values=options==null?null:options.optJSONArray("studios");
        String title=kind.equals("movie")?"工作室（可多选）":"播出平台（可多选）";
        if(values==null||values.length()==0){new AlertDialog.Builder(this).setTitle(title).setMessage("选项尚未加载完成，请稍后再试。").setPositiveButton("关闭",null).show();return;}
        chooseMultiOptions(title,values,studioFilters,()->{},"studio");
    }
    private void chooseMultiOptions(String title,JSONArray options,Map<String,String> selected,Runnable afterSelection,String filterKey){
        String[] labels=new String[options.length()];boolean[] checked=new boolean[options.length()];
        for(int i=0;i<options.length();i++){JSONObject item=options.optJSONObject(i);labels[i]=item==null?"":item.optString("label");checked[i]=item!=null&&selected.containsKey(item.optString("value"));}
        AlertDialog choiceDialog=new AlertDialog.Builder(this).setTitle(title).setMultiChoiceItems(labels,checked,(selectionDialog,index,value)->checked[index]=value).setPositiveButton("应用",(checkedDialog,which)->{
            selected.clear();for(int i=0;i<options.length();i++)if(checked[i]){JSONObject item=options.optJSONObject(i);if(item!=null)selected.put(item.optString("value"),item.optString("label"));}
            afterSelection.run();filterChanged(filterKey);
        }).setNegativeButton("取消",null).create();
        multiChoiceDialog=choiceDialog;
        choiceDialog.setOnShowListener(ignored->{
            Button apply=choiceDialog.getButton(AlertDialog.BUTTON_POSITIVE);
            View.OnKeyListener jumpToApply=(view,keyCode,event)->{
                if(event.getAction()==android.view.KeyEvent.ACTION_DOWN&&keyCode==android.view.KeyEvent.KEYCODE_DPAD_RIGHT&&apply!=null){apply.requestFocus();return true;}
                return false;
            };
            choiceDialog.setOnKeyListener((source,keyCode,event)->jumpToApply.onKey(choiceDialog.getCurrentFocus(),keyCode,event));
            if(choiceDialog.getListView()!=null)choiceDialog.getListView().setOnKeyListener(jumpToApply);
            if(choiceDialog.getWindow()!=null)choiceDialog.getWindow().getDecorView().setOnKeyListener(jumpToApply);
        });
        choiceDialog.setOnDismissListener(ignored->{if(multiChoiceDialog==choiceDialog)multiChoiceDialog=null;});
        choiceDialog.show();
    }
    private void chooseCountry(){
        JSONObject options=optionsCache.get(kind);
        JSONArray countries=options==null?null:options.optJSONArray("countries");
        if(countries==null||countries.length()==0){new AlertDialog.Builder(this).setTitle("地区").setMessage("地区选项尚未加载完成，请稍后再试。").setPositiveButton("关闭",null).show();return;}
        final List<String> labels=new ArrayList<>(),values=new ArrayList<>();
        labels.add("全部地区");values.add("");
        for(int i=0;i<countries.length();i++){JSONObject item=countries.optJSONObject(i);if(item==null)continue;labels.add(item.optString("label"));values.add(item.optString("value"));}
        new AlertDialog.Builder(this).setTitle("地区").setSingleChoiceItems(labels.toArray(new String[0]),values.indexOf(countryValue),(dialog,which)->{dialog.dismiss();countryValue=values.get(which);countryLabel=which==0?"":labels.get(which);filterChanged("country");}).setNegativeButton("取消",null).show();
    }
    private void chooseLanguage(){
        JSONObject options=optionsCache.get(kind);
        JSONArray languages=options==null?null:options.optJSONArray("languages");
        if(languages==null||languages.length()==0){new AlertDialog.Builder(this).setTitle("语言").setMessage("语言选项尚未加载完成，请稍后再试。").setPositiveButton("关闭",null).show();return;}
        final List<String> labels=new ArrayList<>(),values=new ArrayList<>();
        labels.add("全部语言");values.add("");
        for(int i=0;i<languages.length();i++){JSONObject item=languages.optJSONObject(i);if(item==null)continue;labels.add(item.optString("label"));values.add(item.optString("value"));}
        new AlertDialog.Builder(this).setTitle("语言").setSingleChoiceItems(labels.toArray(new String[0]),values.indexOf(languageValue),(dialog,which)->{dialog.dismiss();languageValue=values.get(which);languageLabel=which==0?"":labels.get(which);filterChanged("language");}).setNegativeButton("取消",null).show();
    }
    private void chooseEra(){
        new AlertDialog.Builder(this).setTitle("年代").setSingleChoiceItems(ERA_LABELS,eraIndex,(dialog,which)->{
            dialog.dismiss();eraIndex=which;
            yearFrom=ERA_BOUNDS[which][0]>0?ERA_BOUNDS[which][0]:null;
            yearTo=ERA_BOUNDS[which][1]>0?ERA_BOUNDS[which][1]:null;
            filterChanged("era");
        }).setNegativeButton("取消",null).show();
    }
    private void chooseVote(){
        int selected=minVote==null?0:minVote-5;
        new AlertDialog.Builder(this).setTitle("最低评分").setSingleChoiceItems(VOTES,selected,(dialog,which)->{dialog.dismiss();minVote=which==0?null:which+5;filterChanged("vote");}).setNegativeButton("取消",null).show();
    }
    private void chooseRating(){
        JSONObject options=optionsCache.get(kind);
        JSONArray ratings=options==null?null:options.optJSONArray("ratings");
        if(ratings==null||ratings.length()==0){new AlertDialog.Builder(this).setTitle("分级").setMessage("分级选项尚未加载完成，请稍后再试。").setPositiveButton("关闭",null).show();return;}
        final List<String> labels=new ArrayList<>(),values=new ArrayList<>();
        labels.add("全部");values.add("");
        for(int i=0;i<ratings.length();i++){JSONObject item=ratings.optJSONObject(i);if(item==null)continue;labels.add(item.optString("label"));values.add(String.valueOf(item.opt("value")));}
        String current=ratingIndex==null?"":String.valueOf(ratingIndex);
        new AlertDialog.Builder(this).setTitle("分级").setSingleChoiceItems(labels.toArray(new String[0]),values.indexOf(current),(dialog,which)->{
            dialog.dismiss();
            Integer parsed=null;
            String raw=values.get(which).trim();
            if(raw.matches("\\d+"))parsed=Integer.valueOf(raw);
            ratingIndex=parsed;ratingLabel=which==0?"":labels.get(which);
            filterChanged("rating");
        }).setNegativeButton("取消",null).show();
    }
    private void toggleHide(){
        hideInLibrary=!hideInLibrary;filterChanged("hide");
    }
    private void resetFilters(){
        query="";sortKey="popularity.desc";includeGenres.clear();excludeGenres.clear();
        countryValue="";countryLabel="";languageValue="";languageLabel="";ratingIndex=null;ratingLabel="";minVote=null;
        eraIndex=0;yearFrom=null;yearTo=null;hideInLibrary=false;keywordFilters.clear();studioFilters.clear();
        filterChanged("sort");
    }
    private void searchMedia(){
        EditText search=input("影片名称",false);search.setText(query);
        new AlertDialog.Builder(this).setTitle("搜索影视").setView(search).setPositiveButton("搜索",(dialog,which)->{query=search.getText().toString().trim();refreshFilterPanel();commitFilterSelection();}).setNegativeButton("取消",null).show();
    }

    @Override public void onBackPressed(){
        if(menu.getVisibility()==View.VISIBLE){hideMenu();return;}
        if(!back.isEmpty()){back.pop().run();return;}
        super.onBackPressed();
    }

    // ---------- 纯展示助手（实现见 DiscoveryPresentation，可离线测试） ----------
    static String yearOf(JSONObject item){return DiscoveryPresentation.yearOf(item);}
    static String statusLabel(JSONObject item){return DiscoveryPresentation.statusLabel(item);}
    static int statusColor(JSONObject item){return DiscoveryPresentation.statusColor(item);}
    static String mediaTypeOf(JSONObject item,String fallback){return DiscoveryPresentation.mediaTypeOf(item,fallback);}
    private static void setString(JSONObject item,String key,String value){try{item.put(key,value);}catch(JSONException ignored){}}
    private static void fillIfEmpty(JSONObject item,String key,String value){
        if(value==null||value.isEmpty()||!item.optString(key).isEmpty())return;
        try{item.put(key,value);}catch(JSONException ignored){}
    }
}
