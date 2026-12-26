# Tools（Android）

原生 Android 校园工具箱。9 个内置工具，多数全部本地运行，不受第三方网页限制。

- **技术栈**：Kotlin + Jetpack Compose（Material 3）+ Liquid Glass（[Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)）+ Media3 + OkHttp + DataStore
- **minSdk / targetSdk**：26 / 37，无 Room、无 Hilt(理由见 [设计取舍](#十五设计取舍))
- **数据**：课表、收藏、书签都存本机；只有登录教务 / 拼多多 / 易校园时才会联网

---

## 目录

- [一、功能一览](#一功能一览)
- [二、教务：课表 / 成绩 / 考试 / 选课](#二教务课表-成绩-考试-选课)
- [三、图书](#三图书)
- [四、影视](#四影视)
- [五、链接解析](#五链接解析)
- [六、四级词库](#六四级词库)
- [七、易校园](#七易校园)
- [八、快递信息](#八快递信息)
- [九、P2P 密钥验证](#九p2p-密钥验证)
- [十、倒数日](#十倒数日)
- [十一、构建](#十一构建)
- [十二、代码结构](#十二代码结构)
- [十三、Kotion 插件体系 v2](#十三kotion-插件体系-v2)
- [十四、教务接口约定](#十四教务接口约定)
- [十五、设计取舍](#十五设计取舍)
- [十六、插件市场](#十六插件市场)

---

## 一、功能一览

| 工具 | 主要能力 | 数据来源 |
| --- | --- | --- |
| [教务](#二教务课表-成绩-考试-选课) | 课表同步、成绩查询、考试安排、选课（**插件市场安装后才有入口**） | 学校强智教务系统 |
| [图书](#三图书) | 本地 TXT / DOCX 阅读、4 个在线书源、书城搜索 | 本机 / 第三方公开书站 |
| [影视](#四影视) | 8 个资源站、本地分类、收藏与进度、播放 | 苹果 CMS10 公开接口 |
| [链接解析](#五链接解析) | B站 / 抖音 / 芒果 TV / 咪咕视频 分享链接转直链、普通流地址 | 各平台公开接口 |
| [四级词库](#六四级词库) | 四级词库查询、题库练习、错题本 | 内置离线题库（4688 词） |
| [易校园](#七易校园) | 校园卡余额、消费明细、宿舍电费 | 易校园服务端 |
| [快递信息](#八快递信息) | 拼多多取快递、取件码、身份码 | 拼多多公开接口 |
| [P2P 密钥验证](#九p2p-密钥验证) | WireGuard 密钥强度检查、生成 | 全本地计算 |
| [倒数日](#十倒数日) | 纪念日 / 生日 / 出行的天数倒数，支持每年重复 | 全本地记录 |
| 桌面小组件 | 课表小组件（矮个按上下午切换、高个显示当天全部课程）、倒数日小组件 | 全本地数据 |

---

## 二、教务：课表 / 成绩 / 考试 / 选课

教务已经**插件化**：宿主底部不再有「教务」页签，宿主也不自带教务入口。在「设置 → 插件市场」装上「教务」插件之后，工具页才会出现「教务」入口，点进去是四个页签。所有数据都走**应用内登录留下的会话 cookie**，不用反复输密码。

### 课表

登录学校强智教务系统后自动导入本学期课表，之后按设定间隔后台同步。

**「实时更新」的真相**：强智没有推送接口，Android 也不允许 App 常驻长连接，所以「实时」由这些手段拼成：

| 手段 | 说明 |
| --- | --- |
| 定时后台同步 | 默认每 6 小时，可在「教务账号 → 课表同步」调到最短 15 分钟 |
| 手动刷新 | 课表页右上角刷新按钮 / 下拉 |
| 变动通知 | 同步后与本地比对，新增 / 停课 / 调课 / 换教室都通知，并记在「变动」页（有变动时带角标） |
| 桌面小组件 | 跟着同步结果刷新；小组件矮的时候（放不下几节）按上午 / 下午 / 晚上自动切换，拉高到 4 行（2×4）后改为显示当天全部课程 |
| 上课提醒 | 提前 5–30 分钟通知（体感上最「实时」的部分） |

**已知限制**：

1. 后台任务最快 15 分钟一次；系统 Doze 与厂商省电策略下可能推迟到几小时。
2. 只有教务系统**已发布**的变更才同步得到，通知必然滞后于学校实际操作。
3. 部分学校强智只允许**校内网**访问，校外同步会失败。此时保留上次数据并提示原因，**不会清空课表**。
4. 学校登录若需**验证码**，自动同步失效（登录那步过不去）。
5. **网页导入的课表不会后台自动更新**：有的学校没开接口，只能靠 WebView 手动抓一次；此时后台同步会被跳过（不反复推「同步失败」），课表页顶部会写明。app.do 与 jsxsd 两个接口都试过且导入成功后，标记才解除。

### 成绩

走同一条会话路：GET /xxwcqk/xxwcqkOnkcxz.do（新版一体化）→ 失败再试 /kscj/cjcx_query → 最后补一次 POST 空查询（条件全空 = 全部学期）。每个地址 GET 两遍，因为学校服务器偶尔返回空页。

### 考试安排

**接口流程**（海都学院实地抓包确证，注意是两个页面）：

```
GET  {base}/xsks/xsksap_query   → 查询页，带 xnxqid 学期下拉（selected 即当前学期）
     页面加载后自动执行 queryKsap()：
     document.forms["ksapQueryForm"].action = "/xsks/xsksap_list";
     document.forms["ksapQueryForm"].submit();
POST {base}/xsks/xsksap_list    → 结果页，表单 xqlbmc=&xnxqid=2026-2027-1&xqlb=
```

> **坑**：GET /xsks/xsksap_list 永远返回「未查询到数据」—— 它是不带查询条件的结果页。
> 必须先**访问查询页拿学期，再 POST xnxqid**。参数名是 xnxqid，不是 xnxq01id。

**三层兜底**：

1. **地址**：先按「查询页 → 结果页」正规流程；页面有表单时按表单真实字段提交；
2. **学期**：优先用页面 selected 的那个，再按当前日期推算；查不到换下一个学期（最多 2 次，控制请求数）；
3. **解析**：不写死列号，按表头文字映射（考试课程 / 课程名称 / 考试时间 / 考试地点|考场 / 座位号 / 考试形式 / 备注）。表头可能是 th 也可能是整行 td；「考试场次」列含日期时段时也能取到时间；地点列空则退回「校区 / 考试校区」；整页没有表格时按 div 列表兜底。

日期解析支持 2026-11-21 星期六 19:00~21:00、2026年11月21日(星期六)19:00-21:00、19:00 至 21:00；解析不出日期的（如只写「第 13 周」）也照样显示，不丢弃。

界面按时间排序并标「今天 / 明天 / N 天后」；会话过期提示「去应用内登录」，登录正常但无记录显示「这学期还没有考试安排」（不当错误）。

### 选课

学生选课中心，走同一会话。

---

## 三、图书

工具页「图书」进入，分「书架 / 发现好书 / 设置」三个页签（都跟其他工具一样是常驻页签，点一下就切过去，不会弹窗）。

书架区：搜索框 + 分段筛选（全部 / 在读 / 未读 / 读完）+ 网格书卡。每张卡是「铅字封面 / 书名 / 状态 / 进度条」四层 —— 封面用书名首字放大做铅字效果，有真实封面（在线书）才用图片；进度条只在读过时出现。

### 书架

导入本地 **TXT / DOCX**，段落滚动阅读、进度记忆、字号 / 夜间模式。阅读进度按**段落下标**保存，改字号导致重排也不丢位置。

- **TXT**：UTF-8 / GBK 自动识别（先按 UTF-8 解，替换符超过 1% 就退回 GBK）
- **DOCX**：从 zip 里取 `word/document.xml`，SAX 扫 WordprocessingML，按 `w:p` 分段、`w:t` 取字，`w:tab` / `w:br` 保留制表与换行。页眉页脚、批注、图片不处理；修订里被删掉的文字（`w:delText`）跳过，不会把删掉的句子读出来；表格文字照抽但丢失行列结构
- 类型判定看**内容**而不是只看扩展名（zip 魔数 + 真有 `document.xml`），所以 Octet-Stream 的文件也能认，也不会把 epub 误判成 docx

### 阅读主题与排版

阅读页**不跟 App 全局深浅色走** —— 读小说时想要的是米黄或护眼绿，跟 UI 主题是两回事。五套配色（取自 [墨阅](https://htjjikarctwul.space.mcode.cn/) 的 `tokens.css`，原值照搬）：

| 主题 | 底色 | 主色 |
| --- | --- | --- |
| 纸白（默认） | `#F6F4EE` | `#B3543F` |
| 米黄 | `#F2E7CF` | `#9D5731` |
| 护眼 | `#CFE3C1` | `#4C6A37` |
| 夜间 | `#16181B` | `#CF8F6C` |
| 素灰 | `#E8E8E8` | `#4A6A85` |

排版参数（`ReaderTypography`）：衬线宋体 + **首行缩进两字** + 1.6 倍行高 + 段落间距 10dp，正文最大宽度 720dp（平板/横屏不铺太开）。字号可在阅读页用 A+ / A- 调，字体衬线/无衬线可切（**在线书也认这个开关**）。

> **分页与渲染用同一套样式**：分页时用 Paragraph 量行高、渲染时用 Text 画行，两边字号/行高/字距/字族差一点，每页就会多出一行，末行被底部章节条切掉一半。所以正文样式统一由 `readerBodyStyle` / `readerHeadingStyle` 生成（字距显式写 0，不继承 Material3 的 LocalTextStyle）。

阅读页结构：顶栏是「书名 / 章节名」两行 + 底部一条 **2px 进度线**；底栏是「上一章 / 百分比 / 下一章」。章节标题居中加粗，正文首行缩进。

### 目录

本地 TXT / DOCX 都会从正文里**自动认章节**，认到就在底栏出现「目录」按钮（认不到就不显示，不塞空面板）。点一条直接跳到那一段。

识别规则（`data/book/ChapterParser.kt`，纯函数）：

| 形式 | 例子 |
| --- | --- |
| 中文第 N 章/回/节/卷/篇/集 | 第一章 远古、第十二回 大闹、第3章 回归 |
| 固定章节名 | 序章、楔子、引子、前言、后记、尾声、终章、番外 |
| 英文 | Chapter 3、CHAPTER IV |

**会剔除书前那个「目录」块**：很多 docx（尤其网页导出的）正文开头就排着一串「第一章 远古9」这样的目录行，它们同样命中标题规则 —— 如果不去掉，点「第一章」会跳到目录页而不是正文。判据是**页码**：目录行的标题尾巴挂着页码，正文标题没有；连续 4 条以上带页码的标题就整段当目录丢弃。

### 书签

阅读页顶栏有「书签」按钮，点开可以**收藏当前阅读位置**、查看已有书签、跳回任意一条、删掉不想要的。

- 本地书记**段落下标**，在线书记**章节下标**（两种书的下标体系不一样，靠书 id 区分）
- 同一本书的**同一个位置**重复收藏会就地更新（补摘要、刷新时间），不会堆出一串一模一样的记录 —— 连点两次书签按钮也不会
- 书架页有书签时会出现「书签」入口，点开列出全部书签，点一条直接跳进阅读页的对应位置（本地书跳到那一段，在线书跳到那一章）
- 书签存在图书自己的 DataStore 里（`data/book/BookStore.kt`），跟阅读偏好放在一起；清空书架不会顺手删掉书签
- 「同位置合并」这段纯逻辑抽成了 `mergeBookmark()`，有单测盯着

### 发现好书（4 个内置书源 + 自定义）

内置书源只收**实测跑通「搜索 + 目录 + 正文」全链路**的站 —— 点一下却连不上的源留在书城里，只会浪费用户时间。

| 书源 | 说明 |
| --- | --- |
| 全本小说网 | 经典 HTML 书站，明文正文；搜索是 JSONP + 自定义字符移位加密 |
| 鲲弩小说 | 同上，正文含落霞读书 / 鲲弩小说水印，已做行内水印净化 |
| 新笔趣阁 | 搜索 / 分类 / 目录 / 正文都通；目录一次给全部章节（几千章的大书也不分页） |
| 笔趣阁小说网 | 搜索 / 分类 / 目录 / 正文都通；目录按 100 章一页翻，正文长章节分页自动拼接 |

搜书 → 进书架 → 在线阅读。

> **下线过哪些源**：古腾堡（走 Gutendex API）、维基文库（中文）、互联网档案馆（中文公版）三个源在 2026-12 的实测网络里都连不通（`gutendex.com` / `zh.wikisource.org` / `archive.org` 全部超时或直接失败），已从内置清单里下线。老用户存过的书源选择会自动迁到默认源（全本小说网）；书架里属于这些源的旧书打开时会明说「该书源已下线」，而不是抛一个看不懂的网络错误。
>
> 顺带一提：`www.gutenberg.org` 官网本身是通的，但它的中文大部头正文（几十上百 MB）实测拉不动 —— 拉取要么超时要么长时间无响应，所以没有基于它做内置源。

### 自定义书源

小说站没有影视站那种统一接口（苹果 CMS），每家的 HTML 结构都不一样。所以「图书 → 设置 → 源管理 → + 添加自定义书源」采用**配置驱动**：把几条 CSS 选择器告诉 App，它按配置去抓。

| 字段 | 说明 | 例子 |
| --- | --- | --- |
| 搜索地址 | `{kw}` 会被替换成关键词；留空则该源只能看目录 | `https://example.com/search/{kw}` |
| 搜索结果 | 每条结果的选择器 | `.bookbox` |
| 书名 / 链接 | 在结果块内取书名文字与书籍页链接 | `h4 a` |
| 章节目录 | 书籍页里章节链接的选择器 | `.listmain a` |
| 正文 | 章节页里正文容器 | `#content` |

实现要点（`data/book/CustomBookSource.kt`）：

- **相对链接自动转绝对**（书站的 href 常是 `/book/123/`），以页面真实 URL 为基准，跟随重定向后的地址
- **选择器支持逗号并列**（`#content, .article-content`），站点改版时用户自己加备选，不用等 App 更新
- **选择器没命中时给的是排查提示，不是「没找到」** —— 例如「选择器 .bookbox 匹配到 0 个，如果这个站确实搜到东西了，多半是页面结构变了」
- 自定义源的 key 由**站点地址**派生（`custom:https://…`），改名不会让书签失效；删掉正在用的源会自动退回第一个内置源
- 自定义源不参与分类浏览（每家分类 id 不同），只支持搜索 + 目录 + 正文

> **封面坑**：全本小说网的封面图床 img.c0m.io 在部分机型上 HTTPS 证书链校验失败（服务端只发叶子证书，中间 CA 是 Let's Encrypt 过渡证书 YE1，Android 图片下载器不会自动抓 AIA），所以封面 URL 降级为 HTTP。加载失败会写入「图书」日志。

### 设置页签

「设置」是**常驻页签**（和密钥守护 / 影视的工具设置一个路子）：点一下直接切到这一页，页签一直高亮，不再是「点开弹个框、关掉后页签也不亮」。

页内分三块：

- **在线书源**：显示当前用的书源和可用书源数量，点进去是独立的「图书源管理」页（切换内置 / 自定义源、添加或删除自定义源）—— 内容多，塞在弹窗里要滚很久
- **阅读主题与偏好**：五套配色、衬线字体、正文字号、夜间模式、翻页方式（同时作用于阅读页）
- **书架数据**：清空书架（只清书籍与阅读进度，不动阅读偏好，也不删原位置的 TXT 文件）

---

## 四、影视

工具页「影视」进入，底部五个页签（推荐 / 筛选 / 收藏 / 排行 / 设置），悬浮液态玻璃导航。**观看历史不在底栏**，从右上角时钟图标进。

**推荐 / 排行 / 筛选都是全源的**：和「全源搜索」一样，把**所有启用源**的结果混在一起（各源独立翻页，谁先回来谁先显示，某个源挂掉不影响其他源）。卡片右上角标出这条来自哪个站，点哪条就用**那条自己的源**打开详情。换源、启停源、增删自定义源之后会重新拉一遍。

**筛选页**用 App 自己的分类规则（短剧 / 动漫 / 综艺 / 纪录片 / 电影 / 电视剧），不再跟着影视站变：每个源从自己的「全部」流里往后翻，翻到命中该分类的条目才留（一个源的「全部」流里电影综艺纪录片是混着的，一页可能一条都不命中），所以每个源最多连翻 3 页。选中分类后整页重来。

**搜索是独立的一页**，从右上角放大镜进：搜索框 + 搜索历史 + 结果（左侧竖排各源和条数，可只看某一个源）。搜索和筛选**各有一套状态**，搜完切回筛选，筛选原来的内容还在，不会被搜索结果顶掉。

「设置」页签里管：**自动连播**（从「设置 → 外观」搬过来的，跟播放相关的东西集中在这里）、过滤 AI 影视、影视源管理（10 个内置源 + 自定义站）、**下载管理**、清空收藏、清空观看历史。

**过滤 AI 影视**分四层判定，可信度从高到低：

1. **资源站自己标的分类** —— AI 漫剧会被单独放在「AI漫剧」「漫剧」「动态漫」这类叶子分类里，这是版权方自己打的标，比标题猜测准得多
2. **片名 / 备注里的显式标注** —— AI短剧、AIGC作品、AI配音版、AI-generated video、ChatGPT、可灵AI…；要求 AI 独立成词或紧跟制作类词，所以《AI了，大医生》这种正常片名不会被误伤
3. **AI 短剧的营销套路** —— 开局…、重生后…、尾巴露出来了…；只对**站点归到短剧类**的内容生效，《凡人修仙传》《外挂仙尊》这类正版动画不受影响
4. **简介里资源站打的 AIGC 声明** —— 「本片为AIGC作品」这类尾注

简介是剧情文本，正常剧里也会出现「AI诊断」「女扮男装」这种词，所以简介只认非常窄的一批制作声明。规则用 2026-12 线上 6 个源约 2200 条真实样本校准过：站点自标的 AI 条目 100% 命中，正版作品零误伤。

**过滤第三方广告**（设置页签里可开关）分三种情况处理：

1. **站点自己标注的推广条目** —— 标题 / 备注里写着「含广告」「加微信看片」「本片带广告」，或者被归到「广告」「推广」这类分类里的，直接过滤掉
2. **正片里插了贴片广告** —— 打开详情时会拉一次播放流（只取 m3u8，不下视频），manifest 里带 SCTE-35 广告标记（#EXT-X-CUE-OUT / #EXT-X-DATERANGE 等）的就自动标记，之后不再出现在列表里
3. **烧录进画面的广告** —— 数据上看不出来，所以详情页有「含广告」按钮：看片时发现片头有广告，点一下，这条就永久从列表里隐藏（本地记住，可以再点取消）

标记存在本地 DataStore，误判了能随时撤销。

**下载管理**列出 `Movies/qzkt/` 里已下载的视频（Android 10+ 走 MediaStore，8/9 落应用外部目录），显示大小与位置，可单个删除或全部删除。系统不允许本应用删除的条目会如实提示「请到相册里手动删除」，不假装成功。

### 资源站

10 个苹果 CMS10 格式公开接口（暴风 / 量子 / 360 / 非凡 / 索尼 / 无尽 / 红牛 / 金鹰 / **最大资源** / **光速资源**），分类 id 写死在 VideoSources.kt，逗号分隔的多个 id 当作一次聚合查询。可在「影视 → 设置 → 源管理」里启停与切换，也支持添加自定义采集站（填域名即可）。

> 最大资源（api.zuidapi.com）的 `wd=` 搜索实测不生效（传任何关键词都回全库第一页），所以它被标了 `searchable = false` —— 分类浏览与详情正常，但「全源搜索」会跳过它。另一条：这两位新源都**不支持逗号聚合**，所以它们的 categories 只用于首屏与回退，真正的分类浏览靠 AnimeCategories 本地规则。

### 筛选页签用 App 自己的分类

不再是影视站给的分类，由 data/anime/AnimeCategories.kt 的规则决定：

| 页签 | 命中关键词（片名 + 备注 + 资源站 type/tag/演员/简介） |
| --- | --- |
| 短剧 | 短剧、微短剧、竖屏剧、漫剧、爽文、言情、古装仙侠、重生民国、穿越年代、甜宠、逆袭、虐恋 |
| 电影 | 电影、影片、剧场版、院线、蓝光、动作片、喜剧片、爱情片、科幻片、恐怖片…（排除记录片/动画片/综艺/短剧） |
| 动漫 | 动漫、动画、番剧、国漫、日漫、新番、OVA、泡面番 |
| 综艺 | 综艺、真人秀、脱口秀、晚会、访谈、选秀 |
| 纪录片 | 纪录片、记录片、纪实、专题片、自然探索 |
| 电视剧 | 剧、连续剧、美剧、韩剧、日剧、港剧、台剧（排除短剧/剧场版/电影/综艺/动漫） |

归类优先级：短剧 → 动漫 → 综艺 → 纪录片 → 电影 → 电视剧。取数时从该源「全部」流拿一页再本地筛，一页没命中顺延下一页（最多 3 页）。规则用线上 1200 条真实数据校验过，类型误判 0。

### 其它

- **收藏与进度**：本地 DataStore JSON，按「源：id」隔离，换源不串数据
- **播放**：点剧集进播放器，播放器内可「选集」
- **简介**：详情页优先豆瓣简介，拿不到时用资源站简介并标注来源
- **切换分类会取消上一次仍在跑的翻页**，避免旧数据追加造成重复 key 闪退

> 影视内容全部来自上述第三方公开接口，本项目只做了浏览 / 播放客户端，不存储、不转码、不代理任何视频内容。

---

## 五、链接解析

工具页「链接解析」进入，能吃两类输入：

1. **B站 / 抖音 / 芒果 TV / 咪咕视频 分享链接**：App 里「复制链接」出来的整段文案直接粘贴（b23.tv 短链、带说明文字都行）
2. **普通流地址**：HLS（.m3u8）、DASH（.mpd）、HTTP 直链，不走解析直接播

防盗链站点可在「请求头」里补 Referer / User-Agent / Cookie（每行一个「名称: 值」）。

**清晰度选择**：解析结果卡上有「清晰度」按钮，列出这条链接能选的所有档，选中后**播放和下载都用那一档**。

| 来源 | 档位从哪来 | 换档方式 |
| --- | --- | --- |
| B站 | playurl 的 `accept_quality`（1080P / 720P / 480P / 360P…） | 按选中的 qn 重新取一次流 |
| 抖音 | 分享页 `video.bit_rate` 各档（地址一律去水印） | 解析时各档地址已拿到，直接换 |
| 芒果 TV | PC Web 播放接口的 `streamList`（1080P / 720P / 540P…） | 接口没给地址的档位不能换 |
| 咪咕视频 | 取链接口 `mediaFiles` 的各档（标清 540P / 高清 720P / 蓝光 1080P，未登录固定 540P） | 按选中的档位带 key 重新取一次流 |
| HLS 直链（.m3u8） | 主列表 `#EXT-X-STREAM-INF` 变体（按 RESOLUTION / BANDWIDTH 排） | 直接换子播放列表地址 |

- 「解析设置 → 下载清晰度」设默认上限（最高画质 / 1080P / 720P / 480P）：解析完自动选**不超过它的最高一档**，批量解析也按它取；结果卡上随时能逐条改。
- 平台没给分档（只有一路流）时不显示选择器，行为与以前一致。
- 想要的档位平台没给到（登录 / 大会员限制）时，界面提示实际给到的档位，不静默降级。

**已知限制**：

1. **B站画质受登录状态限制**，不登录一般 720P。想上 1080P，在「解析设置 → 账号」里登录，或把 Cookie: SESSDATA=… 填进请求头。
2. **B站只支持 MP4 直链（durl）**，不合并 DASH：播放器只能塞一个 MediaItem，音视频分离没法合并，接口只回 dash 时明确报错，而不是丢一条没声音的流。
3. **超长视频可能被切成多段**，这时只能播第一段（界面会提示）。
4. **抖音直链有时效**，几小时后失效，重新粘一次分享链接。
5. 抖音作品已删除 / 设为私密时拿不到地址，界面直说，不转圈。**公开作品不需要登录**就能解析（游客态实测能拿到完整作品数据），登录只是多解锁「仅自己可见」的那部分。
6. **咪咕视频游客态最高 540P**：走的是咪咕安卓端公开取链接口（网页端那条要官方 wasm 加密，搬不进 App）。未登录只放 540P；高清 720P / 蓝光 1080P 在接口的 `mediaFiles` 里标着 `needAuth`，要有账号才放。
   - **登录要点**：取链接口认的凭据是 `www.miguvideo.com` 域下的 `UserInfo` Cookie（值形如 `用户id|用户token`；也认 `userInfo` 这份 JSON）。所以在「解析设置 → 账号 → 咪咕视频」里要走**咪咕视频站自己的页面**（`https://www.miguvideo.com/`，点右上角「登录」，用手机号短信验证码登录），**不能只开通行证** `passport.migu.cn` —— 那样拿到的只是通行证会话（pacmtoken / mg_uem_user_id_*），接口不认，表现就是「会员账号也只有 540P」。
   - 也可以在「解析设置 → 账号 → 咪咕视频 → 手动」里直接贴 `UserInfo=用户id|用户token`（电脑浏览器 F12 → Application → Cookies → 找到 UserInfo，复制它的值），这条不依赖内置 WebView。
   - App 会把这份凭据按接口认的形式（`UserId` / `UserToken` 请求头）带上，**能不能上 1080P / 会员内容取决于咪咕给这个账号的权益**——接口下发多少就显示多少，不静默降级；账号权限不够时接口回 `TIPS_NEED_MEMBER`，App 会按「蓝光 → 高清 → 标清」降档重试并如实写出来。受 DRM 保护的片子解析不了，界面直说。

### 抖音的 cookie 处理

抖音的**公开作品不用登录**就能解析 —— 分享页（`www.iesdouyin.com/share/video/{id}/`）给的就是游客态数据，实测能拿到完整的作品信息、图集原图和 BGM。登录只是多解锁「仅自己可见 / 好友可见」的那部分，所以「解析设置 → 账号 → 抖音」是可选项。

分享页要带的 cookie 只有一份主角：**ttwid**。抖音对没带 ttwid 的请求会回**空壳分享页**（`_ROUTER_DATA` 里只有页面元数据、没有作品数据），图文作品尤其明显 —— 现象就是「解析不到」。

| 处理 | 说明 |
| --- | --- |
| 先换 ttwid | 解析前先去字节的 ttwid 注册接口换一个；分享页自己也会下发一个，但第一次请求赶不上，所以要提前换 |
| **ttwid 无条件带上** | 以前写成「jar 为空时才用 ttwid」，可分享页自己会种 cookie，jar 几乎不会是空的 —— ttwid 经常发不出去，游客态解析图文作品就失败，还被误报成「需要登录」 |
| **同名 cookie 只发一份** | ttwid 可能同时以两个域存在（注册接口下发的 + 手动挂到 `iesdouyin.com` 的），原样拼出去是 `ttwid=A; ttwid=B`，服务端取到哪份不确定，有时就被当成没带 |
| **不让 jar 自动附加** | OkHttp 的 `BridgeInterceptor` 会用「按域名匹配到的全部 cookie」**覆盖**请求上已有的 `Cookie` 头 —— 抖音这边关掉自动附加（`LinkCookieJar.autoAttach = false`），cookie 一律由解析器显式拼好带出去 |
| 域名写具体主机名 | OkHttp 的 `Cookie.Builder.domain` 遇到 `.douyin.com` 这种前导点直接抛 `IllegalArgumentException`；而 `douyin.com` 又匹配不上 `www.iesdouyin.com`。用 `iesdouyin.com` |
| 注册失败可重试 | 换 ttwid 失败（网络抖动）时不记「已试过」，下次解析还会再试 —— 以前失败也记，一次失败会让这个进程里之后的抖音链接全都解析不了 |

**下载落盘位置**：

| 系统 | 位置 | 说明 |
| --- | --- | --- |
| Android 10+ | Movies/qzkt/<标题>.mp4 | 走 MediaStore，**不需要存储权限**，卸载应用也还在 |
| Android 8 / 9 | Android/data/com.qzkt.timetable/files/Movies/ | 写公开目录要存储权限，为下个视频弹权限不划算，退回应用目录（完整路径显示在界面，卸载即删） |

**HLS 下载支持什么**：主列表按最高码率选档，分片合并成一个文件；

| 形态 | 处理 |
| --- | --- |
| 普通分片（MPEG-TS） | 合并后存成 `.ts` |
| **AES-128 加密**（`#EXT-X-KEY`） | 取密钥（带播放时的请求头）、逐片解密后合并；IV 用播放列表给的，没给就用分片序号推 |
| 字节范围（`#EXT-X-BYTERANGE`） | 按 `Range` 只取那一段 |
| fMP4（`#EXT-X-MAP`） | 先写初始化段再写分片，存成 `.mp4` |

加密方式是别的（如 SAMPLE-AES）时明说「暂不支持 XXX 加密的 HLS 视频下载」，不下出乱码文件。

**性能**：取流走 OkHttp（连接池 + 断线重连），HLS 分片落盘（256MB LRU，回拖不再走网络），最多预载 120 秒；无歌词文件时歌词区整体隐藏，不做高频刷新。

---

## 六、四级词库

工具页「四级词库」进入。大学英语四级词汇查询、题库练习、错题复习。

| 部分 | 位置 | 说明 |
| --- | --- | --- |
| 解析引擎 | cidaren/CidarenEngine.kt | 题干解析、选项评分、解析生成 |
| 词根词缀表 | cidaren/CidarenAffixes.kt | 前缀 / 词根 / 后缀 / 句式规则 |
| 精讲词条 + 题库 | assets/cidaren/data.json | 851 条精讲词条（带搭配 / 例句 / 词根）+ 160 道题 |
| 完整四级词库 | assets/cidaren/cet4.json | 4536 条四级大纲词表（含音标与释义） |
| 本地状态 | cidaren/CidarenStore.kt | 错题本 / 自定义词库 / 统计，落在 filesDir/cidaren.json |
| 词库导入 | cidaren/CidarenGlossary.kt | JSON / CSV / TXT 解析（字段别名、音标与词性识别） |

**词库合并**：精讲 851 + 四级 4536，按单词去重后 **4688 条**（同名以精讲为准，因为它带搭配、例句、词根）。速查页可按「全部 / 四级 / 精讲 / 自定义」与首字母筛选。数据包约 1MB，在 IO 线程读入并显示加载态，不占首帧。

**忠实度**：引擎是网页版 js/engine.js 的逐函数移植，CidarenEngineTest 用网页版在同一批输入上跑出的 177 条结果（app/src/test/resources/cidaren/fixtures.json）逐条比对题型、来源、答案、置信度、逐项分析条数、解析块与考点/句意文案。

---

## 七、易校园

工具页「易校园」进入。获取安全令牌 → 识别图形验证码 → 发送短信验证码 → 登录 → 查询校园卡余额与消费明细；也可通过 OAuth 查询已绑定的宿舍、电费缴费记录与用电明细（MGS / ZHPF 两种后端）。

- **学校代码**需填本人学校的；10337 只是接口文档里的浙工大示例
- 账号会话通过 **Android Keystore 加密**保存，退出登录会清除本地会话
- **短信请求必须由用户手动触发**，请遵守服务端频控，仅查询本人账号
- 接口可能因学校或服务端版本变化；失败时页面展示服务端错误信息
- 宿舍电费查询要求账号已在易校园 App 绑定房间；查不到绑定房间时切换 MGS / ZHPF 确认后端类型

---

## 八、快递信息

工具页「快递信息」进入。把拼多多「取快递」小程序**用原生语言复刻**进 App：三个页签（取快递 / 身份码 / 个人中心）+ 悬浮胶囊底栏（选中项圆形高亮，与全局底栏共用同一个 `FloatingTabBar`）。

配色（主文字 #151516、次文字 #58595B、弱化 #9C9C9C、拼多多红 #E02E24、选中态 #E53B43、链接 #0076FF、身份码底 #F5F5F5）、字号、间距、图标、文案全部取自页面真实 CSS（1rem = 16dp）与页面资源，不是凭感觉画的。

| 部分 | 位置 | 说明 |
| --- | --- | --- |
| 接口 | data/tools/PddExpressApi.kt | 我的快递：POST .../station/package（body entry_source=24）；身份码：POST .../generate_identification_code；头像昵称：POST .../base/nickname/query |
| 到站包裹 | 同上 | 待取件读 result.combine_list（递归解析、字段多别名）；package_out_list 是**近一周已取出**，单独展示；取件码取 pick_code 并去掉「取件码」前缀与空格 |
| 登录 | ui/tools/ParcelLoginScreen.kt | App 内 WebView 打开拼多多手机号登录页，登录后合并多域 Cookie；**不走微信** |
| 登录态 | data/tools/ExpressStore.kt | Cookie（pdd_user_id / accesstoken）存本机 DataStore；工具「清除数据」一并抹掉 |
| 界面 | ui/tools/PddExpressScreen.kt | 三页签：包裹卡片（取件码 19sp Semibold、可点复制）、空态、近一周已取出、图片预览、身份码（旋转 90° 条形码 + 倒计时） |
| 头像昵称 | PddExpressApi.kt | result.nickname / result.avatar；aes_switch 时用页面同款 AES/ECB 固定 key 解密；拿不到显示「代收点用户」 |
| 条形码 / 二维码 | ui/tools/Code128Barcode.kt | 收件码用 CODE128 原生绘制（与小程序 JsBarcode 逐模块一致）；身份码用 ZXing |
| 深色模式 | PddExpressScreen.kt | 配色按角色定义（PddLight / PddDark + PddSkin），跟随「设置 → 主题」；条形码与二维码保持白底黑条（扫描必需） |
| 内嵌页面 | ui/tools/ParcelPddPageScreen.kt | WebView 内嵌拼多多取快递页（/package 路由）；pinduoduo:// 等深链一律拦截 |

**为什么不用微信**：这两个接口要的只是拼多多自己的登录 Cookie（pdd_user_id / accesstoken 这一套）。带 /weixin/ 前缀的路由会被 302 到 open.weixin.qq.com 的 OAuth，App 里做不到；但 /package 路由不跳转，接口也不校验微信。所以登录方式改成 **App 内 WebView 用手机号登录拼多多**。也保留「粘贴 Cookie」入口（可粘整段 Cookie 或 Copy as cURL 文本）。

请求头与网页一致：手机 Chrome UA、Origin: https://mdkd.pinduoduo.com、Referer: .../package。登录失效时服务端返回 424 / error_code 40001，界面提示重新登录。

---

## 九、P2P 密钥验证

工具页「P2P 密钥验证」进入。粘贴 WireGuard 配置或 Base64 密钥，检查密钥强度与配置风险（私钥可推导公钥是否匹配、预共享密钥、端点与 DNS 设置等），也可生成新密钥对。**全部本地计算**，不联网。

---

## 十、倒数日

工具页「倒数日」进入。纪念日、生日、出行、考试……值得期待和纪念的日子都能记一笔，**全部存本机**（`filesDir/rizi.json`），不联网。

### 界面

打开先看到问候语和「最近的期待」大卡（距最近一个未来日子还有几天，当天会变成「就是今天 · 好好庆祝」）；下面是「全部 / 未来 / 过去」筛选页签和卡片列表。卡片上的大数字就是天数，点过去的日子可以在 **天 ↔ 年** 之间切换（1 年 = 365 天）。右上角进入搜索，右下角「+」新建。

### 记录的字段

| 字段 | 说明 |
| --- | --- |
| 名称 / 备注 | 名称最长 30 字，备注最长 120 字 |
| 目标日期 | 系统日期选择器，本地日历日 |
| 分类 | 生活 / 旅行 / 纪念日 / 生日 / 工作 / 学习 |
| 主题颜色 | 五个预设色 + 自定义色值；卡片大数字与圆点用它 |
| 每年重复 | 适合生日和纪念日：自动倒数**下一个周年日**（2/29 在平年顺延到 3/1，与网页版行为一致） |

### 实现说明

- 原生 Compose 实现（不是 WebView），设计值取自网页版真实 CSS：主色 `#e86f51`、Hero 墨绿卡 `#293c35`、深色主题按角色整套替换并跟随 App 主题
- 日期算法（周年日、天数差、天/年换算）是纯函数，23 条单测覆盖（含闰年 2/29、同日、排序与搜索）
- 数据字段与同名网页版（localStorage `rizi-countdown-events-v1`）一致，方便以后互通
- **桌面小组件**：长按桌面 → 小组件 → 倒数日，桌面直接看最近要来的日子（小组件拉高能放两三条；App 里改完日子会立刻刷新）
- 首次打开带三条示例记录（新年倒计时 / 出发去旅行 / 开始健身），改动后不再恢复

---

## 十一、构建

本项目自带一套**免安装**的构建工具链（不需要系统里预先有 JDK 或 Gradle）。

### 1. 准备工具链

.toolchain/ 目录（不入 git）里需要两个东西：

```bash
cd qzkt/.toolchain

# JDK 21（清华镜像，约 205 MB）
curl -L -o jdk21.zip \
  "https://mirrors.tuna.tsinghua.edu.cn/Adoptium/21/jdk/x64/windows/OpenJDK21U-jdk_x64_windows_hotspot_21.0.12.1_1.zip"
unzip -q jdk21.zip && mv jdk-21.0.12.1+1 jdk-21

# Gradle 9.6.0（腾讯云镜像，约 150 MB）
# 版本不能低于 9.6.0：AGP 9.4.1 要求的最低 Gradle 版本就是它
curl -L -o gradle.zip "https://mirrors.cloud.tencent.com/gradle/gradle-9.6.0-bin.zip"
unzip -q gradle.zip   # 解压出 gradle-9.6.0/
```

gradle.properties 里的 org.gradle.java.home 指向 .toolchain/jdk-21，换别处的 JDK 就改这一行。

### 2. 指向 Android SDK

local.properties 里写你的 SDK 路径：

```properties
sdk.dir=C:/Users/<你的用户名>/AppData/Local/Android/Sdk
```

需要 platforms;android-37.0 与 build-tools。缺的话 AGP 会自己从 dl.google.com 下载。

### 3. 编译

```bash
cd qzkt

# 本机没有系统级 JDK，先指到项目自带的那份（gradlew 本身要用 java 启动）
export JAVA_HOME="$PWD/.toolchain/jdk-21"     # Windows: set JAVA_HOME=%CD%\.toolchain\jdk-21

./gradlew :app:assembleDebug                  # Windows: gradlew.bat :app:assembleDebug
```

首次运行 ./gradlew 会自己下载 Gradle 9.6.0 —— gradle/wrapper/gradle-wrapper.properties 的 distributionUrl 已指向腾讯云镜像，不走 GitHub。

产物：app/build/outputs/apk/debug/app-debug.apk

跑单元测试：

```bash
./gradlew :app:testDebugUnitTest
```

报告在 app/build/reports/tests/testDebugUnitTest/index.html。

### 4. 装到手机

```bash
# 手机开 USB 调试后
%LOCALAPPDATA%/Android/Sdk/platform-tools/adb.exe install -r app/build/outputs/apk/debug/app-debug.apk
```

> **.toolchain/gradle-9.6.0 是干什么的？**
> 搭环境时本机没有任何 Gradle，得先用它跑一次 gradle wrapper 才能生成 gradlew。
> 生成之后日常编译只用 ./gradlew 就够了，那份 Gradle 可以删掉（JDK 不能删）。
>
> **关于依赖仓库**：settings.gradle.kts 里把阿里云和腾讯云的 Maven 镜像排在
> mavenCentral() 前面。原因是 Kotlin 的 kotlin-compiler-embeddable 在 Maven Central
> 上是个 301 跳到 GitHub Releases 的条目，而国内网络到 GitHub 的 TLS 常常直接失败；
> Gradle 遇到网络错误不会自动回退到下一个仓库，所以必须让镜像先命中。
> 如果你的网络能直连 GitHub，可以把这个顺序调回去。

---

## 十二、代码结构

```
core/src/main/kotlin/com/qzkt/kotion/   Kotion 插件框架（:core，纯 Kotlin、无 Android 依赖）
├── KotionPlugin.kt          插件协议：name / version / dependsOn / priority / requiresApi / setup
├── PluginApi.kt             PluginAPI：registerTool / registerCommand / registerLintRule / on / 命名空间配置 / 日志
├── PluginHost.kt            宿主：拓扑排序加载、失败隔离与注册回滚、注册表查询
├── EventBus.kt              事件总线（订阅者异常互相隔离）
├── Config.kt                命名空间化配置（filesDir/kotion/plugins.json）
└── v2/                      ★ Kotion v2 运行时（见下节）：依赖解析 / 生命周期 / 事件总线 v2 / 清单 AST / 动态加载
ui-common/src/main/kotlin/com/qzkt/timetable/       公共 UI 底座（:ui-common，包名不变，宿主与插件共用）
├── ui/common/               玻璃组件（LiquidGlass / GlassCard / GlassTopBar / SectionCard）、FloatingTabBar、GlassIcons
├── ui/theme/                QzktTheme / UiTokens 设计令牌（SplashOverlay 因引用宿主资源留在 app）
└── plugin/                  ComposableToolScreen：Compose 页面工件（实现 core 的 PluginArtifact）
plugin-rizi/src/main/kotlin/com/qzkt/timetable/      第一个物理拆出的插件（:plugin-rizi，包名不变）
├── plugin/rizi/             RiziPlugin：倒数日插件声明
├── data/rizi/               RiziStore：倒数日存储与日期算法（纯函数，有单测）
├── ui/tools/                RiziScreen：倒数日页面
└── widget/                  RiziWidget + Updater：桌面倒数日小组件（receiver 清单仍在 app）
plugin-keycheck/src/main/kotlin/com/qzkt/timetable/  第二个物理拆出的插件（:plugin-keycheck，包名不变）
├── plugin/keyguard/         KeyGuardPlugin：密钥守护插件声明（引擎日志钩子接框架出口）
└── ui/tools/                KeyGuardScreen / KeyCheckScreen / KeyCheckEngine / KeyGuardStore / Totp / BiometricUnlock（KeyCheckEngineTest / TotpTest 随迁）
plugin-parcel/src/main/     第三个物理拆出的插件（:plugin-parcel，包名不变）
├── kotlin/com/qzkt/timetable/plugin/parcel/   ParcelPlugin：插件声明（日志 + 出网 DNS 钩子，宿主注入 Ipv4FirstDns）
├── kotlin/com/qzkt/timetable/ui/tools/        PddExpressScreen / ParcelLoginScreen / ParcelPddPageScreen / PddAccountTab / ParcelPickupScreen / Code128Barcode
├── kotlin/com/qzkt/timetable/data/tools/      PddExpressApi / ExpressStore / ParcelStore / ParcelPickupWebData（8 个测试随迁）
├── assets/parcel/             mdkd_package_capture.json：内置抓包快照（library assets 合并进 APK，运行时路径不变）
└── res/drawable/            pdd_tab_*：快递底栏三个图标（模块自有 R）
plugin-cidaren/src/main/    第四个物理拆出的插件（:plugin-cidaren，包名与 assets 路径不变）
├── kotlin/com/qzkt/timetable/plugin/cidaren/  CidarenPlugin：插件声明（日志 + AI 出网 DNS 钩子）
├── kotlin/com/qzkt/timetable/cidaren/         CidarenScreen / CidarenEngine / CidarenModel / CidarenStore / CidarenAi / CidarenGlossary / CidarenAffixes（3 个测试随迁）
└── assets/cidaren/          data.json + cet4.json：词库与题库（context.assets 路径不变，零改动）
plugin-yxy/src/main/        第五个物理拆出的插件（:plugin-yxy，包名不变）
├── kotlin/com/qzkt/timetable/plugin/yxy/      YxyPlugin：插件声明（日志 + 出网 DNS 钩子）
└── kotlin/com/qzkt/timetable/yxy/             YxyScreen / ElectricityScreen / YxyClient / YxySecureStore（Keystore 会话）/ ElectricityHistoryStore（YxySignerTest 随迁）
plugin-book/src/main/       第六个物理拆出的插件（:plugin-book，包名不变）
├── kotlin/com/qzkt/timetable/plugin/book/     BookPlugin：插件声明（日志 + 出网 DNS 钩子）
├── kotlin/com/qzkt/timetable/data/book/       BookStore（DataStore）/ 内置与自定义书源 ×5 / ChapterParser / DocxText / BookLog（钩子）
└── kotlin/com/qzkt/timetable/ui/book/         BookshelfScreen / ReaderScreen / PagedReader / BookRoot（单入口工件，三页内部导航；NovelPagingRealBookTest 随迁）
plugin-jw/src/              第七个物理拆出的插件（:plugin-jw，工具插件：教务接口层 + 教务页 UI + 「教务」工具入口，包名不变）
├── main/kotlin/com/qzkt/timetable/jw/     JwAdapter「登录 + 读课表」抽象 / ExamInfo / GradeInfo / qz/（QzHttp 限速与单飞、双适配器）/ parse/ + JwHooks（日志/DNS/JwCredentials 钩子）（15 个测试随迁）
├── main/kotlin/com/qzkt/timetable/model/  CourseSession / Term / SyncReport（宿主的课表域、同步、小组件按原 import 使用）
├── main/kotlin/com/qzkt/timetable/ui/     academic/（聚合页壳 + 考试页）/ grades/（成绩页）：页面在插件里，宿主的数据与导航经桥注入
└── main/kotlin/com/qzkt/timetable/plugin/jw/  JwPlugin（注册「教务」工具，工具 id = academic）+ AcademicHostBridge（宿主 ↔ 插件的桥，宿主在组合期注入）
plugin-anime/src/           第八个物理拆出的插件（:plugin-anime，能力插件：影视/播放器，包名不变）
├── main/kotlin/com/qzkt/timetable/data/anime/   AnimeStore（DataStore）/ 番剧源 / 豆瓣简介 / 分类过滤 + AnimeHooks（钩子）（7 个测试随迁）
├── main/kotlin/com/qzkt/timetable/ui/anime/     番剧列表 / 详情 / 源管理 / ViewModel（CustomSourceUrlTest 随迁）
├── main/kotlin/com/qzkt/timetable/ui/player/    PlayerScreen / PlaybackService（manifest 随库合并）/ Resolve 系列 / link/ 解析器 ×4（19 个测试随迁）
└── main/res/layout/                             view_player_video / view_player_controls（播放器自定义布局，模块自有 R）
app/src/main/kotlin/com/qzkt/timetable/
├── QzApp.kt                    手写的依赖容器（没有用 Hilt）＋ Kotion 插件宿主（AppContainer.kotion）
├── plugin/                     宿主组装层：KotionBootstrap（配置式加载 + 内置插件清单）+ ExternalPlugins（外置 dex 动态源，filesDir/kotion/plugins/）
├── MainActivity.kt
├── data/
│   ├── AppSettings / SettingsStore / TimetableStore / TimetableRepository
│   ├── AppLogStore.kt          应用日志（filesDir/logs/app.log，私有、有上限、自动脱敏 token/cookie）
│   ├── PluginLog.kt            插件日志统一入口：tag = 插件名，异步写入上面那份 app.log
│   ├── LogFilters.kt           日志行解析 / 按插件筛选（纯函数，有单测）
│   ├── net/Ipv4FirstDns.kt     ★ 出网 DNS：IPv4 优先（所有 OkHttp 客户端共用）
│   ├── anime/                  影视：模型、资源站客户端、本地分类规则（AnimeCategories）、收藏与进度
│   ├── book/                   图书：4 个在线书源、本地 TXT / DOCX 解析、封面归一化
│   ├── backup/                 设置 + 书架 + 追番的备份恢复
│   └── update/                 检查更新（GitHub Releases）
├── sync/                       WorkManager 定时同步、通知、上课提醒闹钟
├── widget/                     Glance 桌面小组件（课表；倒数日小组件在 :plugin-rizi）
└── ui/
    ├── QzktApp.kt              导航壳：工具页为起始页，底部「工具 / 设置」两个页签（教务入口改由插件提供）
    ├── grid/                   课表周视图
    ├── academic/CourseSelectScreen.kt   选课页（xsxk 轮次状态在宿主 MainViewModel，留宿主）
    ├── tools/                  工具页与各工具入口（倒数日 / 密钥守护 / 快递信息 / 四级词库 / 易校园 / 图书 / 影视分别在 :plugin-rizi / :plugin-keycheck / :plugin-parcel / :plugin-cidaren / :plugin-yxy / :plugin-book / :plugin-anime）
    ├── settings/               外观 / 影视源 / 存储管理 / 关于 / 日志（可按插件筛）
    ├── account/ log/ debug/ setup/ web/   账号 / 变动日志 / 调试 / 配置向导 / 网页导入
    └── common/                 开屏动画 SplashOverlay（其余公共组件与主题在 :ui-common）
```

---

## 十三、Kotion 插件体系 v2

v2 是插件框架的第二版：**不改动既有 `com.qzkt.kotion` 类**，全部新增能力落在新包 `com.qzkt.kotion.v2`，与既有类通过 `PluginLogger` / `ToolDescriptor` 对接。设计规范与可运行实现见 `tools/kotion/`。

> **想自己写插件？** 看 **[docs/第三方插件开发指南.md](docs/第三方插件开发指南.md)** —— 从写插件类、打成制品、装进手机，到上架仓库与已知的坑（资源用不了、dex 必须只读等）。
>
> **插件装上就出现在工具页，宿主不用改代码**：插件在 `setup()` 里 `registerTool` 并给一个
> `ComposableToolScreen` 页面工件，工具页的入口由插件注册表动态生成，点进去走宿主的一条通用路由
> `plugin_tool/{toolId}`。图标名、标题、副标题都由插件自己给（见指南第五章）。

### 已落地

| 能力 | 实现 | 状态 |
| --- | --- | --- |
| 依赖解析 | `v2/DependencyResolver.kt` | **已接入宿主**（`KotionConfig.useV2Resolver`，默认 false 可一键回滚） |
| 生命周期状态机 | `v2/PluginLifecycle.kt` | 已落地，未接宿主 |
| 事件总线 v2 | `v2/EventBusV2.kt` | 已落地，未接宿主 |
| 清单 AST 版本 | `v2/ManifestAst.kt` | 已落地，未接宿主 |
| 动态加载 | `v2/DynamicLoader.kt` | 已落地，未接宿主 |
| 工具页动态入口 | `app/.../ui/tools/ToolsModel.kt` | **已接入宿主**（插件注册即出现在工具页，宿主零改动） |
| CLI 与仓库规范 | `tools/kotion/python/` | 已落地，73 项 Python 单测通过 |

### v2 解析器与 v1 的差别

v1 的 `topoSort` 只按依赖**名字**排序：依赖不存在时插件静默失效，用户看不出原因。v2 把依赖检查升级为「名字存在 **且版本匹配**」，并补上冲突 / 成环 / 能力缺失的诊断：

- 依赖缺失、版本不匹配 → 插件被跳过，`pluginErrors` 里有明确原因
- 依赖成环 → 环上插件全部跳过并标出原因
- 能力（provides / requires）→ 提供者先于消费者加载
- 同层排序确定：priority 降序 + 名字升序，**跨设备顺序一致**

开关默认关闭，打开后行为收紧（原本静默失效的插件会变成「明确被跳过」），上线前建议先跑 `kotion plan` 看影响面。

### 目录

```
core/src/main/kotlin/com/qzkt/kotion/v2/   v2 运行时（:core 内，随宿主一起编译）
core/src/test/kotlin/com/qzkt/kotion/v2/   v2 单测（34 条：SemVer / 解析器 / 生命周期 / 事件总线 / 清单 AST）
tools/kotion/
├── python/kotion/          可移植核心 + CLI：semver / resolver / manifest / repo / ed25519 / store
├── python/tests/           73 项 Python 单测 + golden 向量（与 Kotlin 侧共用同一份）
├── schema/                 插件清单 v2、仓库索引 v1、仓库元信息 v1 的 JSON Schema
├── docs/                   8 篇设计规范（基线 / 生命周期 / 事件总线 / 依赖解析 / AST / CLI / 仓库 / 迁移指南）
├── examples/               示例清单、可安装插件包、已签名示例仓库
└── tools/                  dexdump.py（APK 取证）、make_example_repo.py、verify.sh
```

### 跑验证

```bash
# Kotlin 侧：v2 单测 + 自检程序
./gradlew :core:test
java -cp core/build/libs/core.jar:<kotlin-stdlib>:<serialization-json> com.qzkt.kotion.v2.SelfCheck

# Python 侧：单测 + CLI 端到端 + 仓库验签
cd tools/kotion/python && python -m unittest discover -s tests
cd tools/kotion && python -m kotion.cli validate examples/plugins/hello-kotion/manifest.json
cd tools/kotion && python -m kotion.cli repo verify examples/repo
```

### 修复过的 SDK 编译问题

SDK 交付时 Kotlin 部分**未编译验证过**，并入工程后发现 3 处编译错误，已修：

1. `SemVer.kt` 把范围子句类型写成了 JDK 的 `Comparator`（接口，无构造器）→ 改为自己的 `Clause`；
2. `SemVer.kt` 同类错误：`listOf(Comparator(op, base))` → `listOf(Clause(op, base))`；
3. `ManifestAst.kt` 的 `return JsonObject(out), steps` 被解析成「返回 JsonObject」+「独立表达式」，Kotlin 不认这种写法 → 显式 `Pair(...)`。

`ManifestAstTest.kt` 里若干 JSON 字面量的双引号未转义，也一并补上。

---

## 十四、教务接口约定

强智不同代的产品接口完全不同，所以做了两个适配器，由 SmartQzAdapter 自动选。

### ① jsxsd 网页版（地址里含 /jsxsd）—— 几乎每所学校都有

```
POST {base}/Logon.do?method=logon&flag=sess   → "<scode>#<sxh>"
     必须带 X-Requested-With: XMLHttpRequest（登录页里是 jQuery 调的，
     不带这个头服务器会把登录页整页返回来）
     用 scode/sxh 把「学号%%%密码」搅成 encoded（算法见 QzJsxsdLogin）
POST {base}/xk/LoginToXk                      → loginMethod/userAccount/encoded，拿会话 cookie
GET  {base}/xskb/xskb_list.do                 → 整学期课表 HTML（每门课自带周次）
GET  {base}/framework/xsMain_new.jsp?t1=1     → 当前周次 / 总周数
GET  {base}/xxwcqk/xxwcqkOnkcxz.do            → 成绩
GET  {base}/xsks/xsksap_query                 → 考试查询页（拿学期选项）
POST {base}/xsks/xsksap_list                  → 考试结果页（xnxqid=<学期>）
```

### ② app.do 移动端接口 —— 只有一部分学校开放

```
GET {base}?method=authUser&xh={学号}&pwd={密码}
  → {"flag":"1","msg":"...","token":"..."}      之后所有请求带请求头 token
GET {base}?method=getCurrentTime&currDate=yyyy-MM-dd
  → {"xnxqh":"2026-2027-1","zc":"3"}
GET {base}?method=getKbcxAzc&xh={学号}&xnxqid={xnxqh}&zc={周次}
  → [{...}, ...]
```

SmartQzAdapter 的选法：地址里有 jsxsd 就先试网页版，否则先试 app.do；只有「网络不通」和「这个接口在这儿不存在」（JwException.wrongProtocol）才换另一个，**网关拦截和账号密码错会直接上报**。

### 频控：三条路共用一个闸门

考试 / 成绩 / 课表打的是同一台网关，学校对「同一会话短时间多次请求」非常敏感 —— 实测超量会**直接注销登录**并返回「您操作系统过于频繁，已被注销登录，正常使用请勿高频操作！」。

所以 QzHttp 的客户端上装了两层拦截器：

| 层 | 类 | 作用 |
| --- | --- | --- |
| 请求单飞 | QzRequestGate | 同样的 GET 3 秒内只真正发一次（连点、来回切页面、后台同步与手动刷新撞车都不重复占用配额）；「空页重试」用 X-Qz-No-Cache 头绕过缓存 |
| 全局限速 | QzRateLimiter | 相邻请求最少间隔 1 秒；一旦识别到限流页，全局静默 10 分钟，期间成绩 / 课表也一起停 |

识别到限流后，界面会明确提示「操作过于频繁、已注销登录，请重新登录并等待」，而不是误报「登录失效」。

### 出网 DNS：IPv4 优先

所有 OkHttp 客户端（教务、影视、图书、易校园、拼多多、更新检查、播放器）都装 `Ipv4FirstDns`：解析结果里 **IPv4 排前面，IPv6 一个不丢地排在后面当备用**。

原因是线上日志里 `bfzyapi.com/[2a03:2880:...]:443` 反复超时 —— 手机网络常常「IPv6 能解析但连不上」，OkHttp 按 DNS 返回顺序逐个尝试，于是每次都先撞满 `connectTimeout(15s)` 才回落 IPv4，用户看到的就是影视页一直转圈。IPv4 优先把这次白等省掉了；纯 IPv6 网络（没有 A 记录）时顺序不变，不受影响。

---

## 十五、设计取舍

### 学校前台有网关校验怎么办

登录页要用浏览器执行 JS 才能拿到「通行证」，纯 HTTP 客户端请求 Logon.do 会被前面一层网关拦下，返回 {"flag1":2,"msgContent":"请先登录系统"}。**账号密码登录在这类学校走不通**，适配器会认出这个响应并明确告诉用户，而不是含糊地报「密码错误」。

正确做法是**在应用内登录一次**：

```
WebView 里登录 → 会话 cookie 存进设置 → 后台定时同步拿这个 cookie 直接拉页面
```

会话过期时同步会提示「请打开应用重新登录一次」（数据保留，不反复推失败通知）。

**会话客户端不带 CookieJar**：用带 jar 的客户端请求已有会话时，服务器重定向到登录页会下发新的 Set-Cookie，jar 收到后**覆盖**手动设的会话头，之后的请求全变成未登录状态（用户会看到「明明刚登录，却说登录失效」）。所以拉数据用 QzHttp.statelessClient()。

### 为什么不用 Room / Hilt

课表数据一学期只有几百条，整份存 JSON 文件 + 内存索引足够，查询是毫秒级；去掉 Room 就同时去掉了 KSP 代码生成插件（KSP 和 Kotlin 版本必须严格配对，是这个项目里最容易在换环境时炸掉的一环）。依赖注入只有七八个对象，手写容器更省事。

数据层抽象在 TimetableStore 后面，日后想换 Room 只改实现。

### Liquid Glass 毛玻璃

界面走 [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)（`io.github.kyant0:backdrop`）—— 不是简单的半透明遮罩，而是**采样控件背后的真实内容**做模糊与边缘折射。

| 部分 | 说明 |
| --- | --- |
| 背景录制 | `MainActivity` 用 `LiquidGlassBackdropHost` 把渐变背景录进 GraphicsLayer，控件据此采样 |
| `glassSurface()` | 任意 Composable 加液态玻璃底板：`vibrancy()` 提饱和 + `blur()` 模糊 + `lens()` 折射 + 边缘高光 + 投影 |
| `LiquidGlassCard` | 玻璃卡片，圆角统一 28dp（令牌 `UiTokens.radiusXl`）；模糊 12dp / 折射 18·24（强调态 18 / 24·30）/ 高光 0.8 + 内阴影 0.16 + 边缘发丝描边；`GlassCard` 已切到它 |
| `FloatingTabBar` | 悬浮胶囊底栏，**所有多页签工具统一用它**：工具页 / 教务（课表·成绩·考试·选课）/ 图书（书架·书城·设置）/ 影视（推荐·筛选·收藏·排行·设置；历史在右上角）/ 四级词库（练习·词库·错题·设置）/ 快递信息（取快递·身份码·个人中心）/ 链接解析（首页·批量·任务·设置）。系统手势条 inset 由组件自己处理 |

**两个必须知道的坑**：

1. **`lens()` 对不支持的形状会直接抛异常**，不是静默跳过。它只认 `AbsoluteRoundedCornerShape` 和 kyant 自己的圆角形状——`RoundedCornerShape` 虽然也是 `CornerBasedShape` 却**不在白名单**。所以 `glassSurface()` 先判形状，不支持就只留模糊+高光。
2. **`io.github.kyant0:shapes` 是 runtime 依赖，编译期看不到**，不能 `import com.kyant.shapes.*`。

**兼容性**：`RenderEffect` 需要 API 31、AGSL 折射需要 API 33。库内部自己判断，低版本上效果函数静默跳过，只剩半透明底色（观感等同旧版玻璃卡），不会崩。没有 backdrop 宿主时（如 Dialog 独立窗口）也会退化成半透明底色而不是变透明。

### 设计体系：设计令牌 + 玻璃组件

UI 重构先打**地基**，再按骨架类型铺页面。地基分三层：

**① 设计令牌**（`ui/theme/DesignTokens.kt` → `object UiTokens`）

改造前实测：圆角散着 **16 种**（4/6/8/10/12/14/16/18/19/20/22/24/26/28/34dp）硬编码 83 处，`MaterialTheme.shapes` 只用 9 处；间距与字号同样各写各的，翻一个页面就看到另一种圆角。现在收敛成一套：

| 类别 | 令牌 |
| --- | --- |
| 圆角 | `radiusXs` 8 / `radiusSm` 12 / `radiusMd` 16 / `radiusLg` 20 / `radiusXl` 28 / `radiusPill` 999 |
| 间距 | `spaceXxs` 2 / `spaceXs` 4 / `spaceSm` 8 / `spaceMd` 12 / `spaceLg` 16 / `spaceXl` 24 / `spaceXxl` 32 |
| 字号 | `textMicro` 10 / `textCaption` 12 / `textBody` 14 / `textBodyLarge` 16 / `textTitle` 20 / `textDisplay` 24 |

**② 公共玻璃组件**（`ui/common/GlassComponents.kt`）

以前每个页面各写各的空状态（30 个页面 30 种写法）、各写各的顶栏。现在统一：

| 组件 | 用途 |
| --- | --- |
| `GlassTopBar` | 玻璃顶栏：返回 / 自定义 navigationIcon / 标题 + 副标题 / 右侧 actions |
| `GlassCard` | 玻璃卡（`emphasized` 强调态） |
| `GlassIconBadge` | 图标底座，统一 12dp 圆角小玻璃片 |
| `GlassSectionHeader` / `GlassPageHeader` | 分组标题 / 页面大标题 |
| `GlassListRow` | 统一列表行（图标 + 标题 + 副标题 + 尾部） |
| `GlassEmptyState` / `GlassLoadingState` / `GlassErrorState` | 空 / 加载 / 出错三态 |

**③ 全量铺开**

所有页面都按同一套规则换过一轮：顶栏统一 `GlassTopBar`（都带副标题）、卡片统一玻璃、空 / 加载 / 出错三态统一、圆角间距字号全部令牌化。改造是纯视觉层，不动业务逻辑。

| 分组 | 页面 |
| --- | --- |
| 工具入口 | 工具页、教务课表、影视中心（三个示范页） |
| 教务 | 教务账号、成绩、考试安排、选课 |
| 图书 | 书架、书源管理（阅读页保留独立配色，见下） |
| 影视 | 影视详情、影视源管理 |
| 解析 | 链接解析首页 / 批量 / 登录 / 设置 / 任务中心 |
| AI | AI 对话、AI 设置 |
| 工具 | 倒数日、快递信息、密钥守护、访问锁、快递登录、拼多多取快递页 |
| 其它 | 全局设置、应用日志、接口原始返回、首次配置向导、应用内登录 |

**刻意没改的**：阅读页（`ReaderTheme` 自带一套墨阅配色，玻璃会和它打架）、播放器浮层（压在视频上的深色控制层）、拼多多「个人中心」页签（1:1 复刻小程序原样式，含自带的 `PddSkin` 配色）、WebView 的错误 / 空白页警示卡（红底与黄底是「出错了」的信号，不能被玻璃灰冲淡）。

### 悬浮底栏（不带遮罩）

底栏**不用**液态玻璃：胶囊背后那层实时模糊本身就是一层遮罩 —— 内容从底下划过时看到的是一片磨砂，底栏像贴在内容上的一层膜，而不是浮在上面的控件。现在底栏是**实色胶囊 + 细描边 + 投影**，胶囊周围的内容原样透出来，投影落在内容上。

底栏还做了两件事，让它「真浮」而不是「占一块布局」：

| 做法 | 说明 |
| --- | --- |
| `Modifier.floatingBarOverlay()` | 放进 Scaffold 的 `bottomBar` 槽位时向 Scaffold 报告 0 高度，同时把整块底栏往上挪自己那么高：内容区一路铺到屏幕底部，胶囊浮在内容**之上**，列表从它底下穿过去 |
| `floatingTabBarBottomInset()` | 胶囊占掉的底部高度（胶囊 + 留白 + 系统手势条），**加在可滚动内容的尾部**（`LazyColumn` 的 `contentPadding` / 滚动 `Column` 的尾部 padding）。加在容器上内容就到不了胶囊底下，等于没浮起来 |

全局底栏（工具页 / 设置页）直接画在内容层上，其余模块页走 `floatingBarOverlay()`，两者视觉一致。

### 顶栏（不带遮罩）

顶栏同理**不用**液态玻璃：顶栏那层实时模糊也是一层遮罩 —— 列表从底下滚过时看到的是一片磨砂，顶栏像贴在内容上的一层膜，而不是浮在上面的控件。现在全 App 的顶栏都是**实心面板 + 细描边 + 投影**，内容从它底下正常滚过去，投影落在内容上。

实现方式：`GlassTopBar` 新增 `masked` 参数（默认 `true`）。`masked = false` 时不再走 `glassSurface()`，改用 `shadow(elevation = 12.dp)` + `background(surface.copy(alpha = 0.97f))`，描边从白色高光换成 `outlineVariant.copy(alpha = 0.55f)` 的发丝线。

| 范围 | 页面 |
| --- | --- |
| 影视 | 推荐 / 筛选 / 收藏 / 排行 / 设置、影视详情、影视源管理、链接解析（首页 / 批量 / 登录 / 设置 / 任务中心） |
| 图书 | 书架、书源管理 |
| 教务 | 成绩、考试安排、选课 |
| 四级词库 | 词库 |
| 易校园 | 易校园、 Electricity |
| 快递 | 取快递、拼多多页、拼多多登录 |
| 密钥守护 | 密钥守护、密钥校验 |
| 倒数日 | 倒数日 |

工具页之外，**App 的顶级页顶栏也一并改了**：课表、全局设置、应用日志、插件市场、接口原始返回（调试）、教务账号、应用内登录（Web 导入）。`GlassTopBar` 目前全仓库 30 个调用点全部是 `masked = false`，已经没有带模糊遮罩的顶栏了。

### 设置页：入口 + 子页

设置首页只列**分类入口**，具体设置项拆成二级子页。

以前是一个设置页把所有设置铺成一条长列表（个性化 / 存储 / 备份 / 插件 / 日志 / 关于），想改一项得先滚过一大半屏幕。现在首页一眼看清有哪几类设置，点进去才是那一类的内容。

| 入口 | 子页 | 内容 |
| --- | --- | --- |
| 个性化 | `settings_personalization` | 主题模式、动态取色、强调色、浅色 / 深色背景 |
| 存储与缓存 | `settings_storage` | 软件占用、播放 + 图片缓存清理 |
| 数据备份 | `settings_backup` | 导出 / 导入设置、书架与追番进度 |
| 插件管理 | `settings_plugins` | 插件市场入口、插件启停与移除、插件命令 |
| 应用日志 | `app_logs` | 独立路由，直接跳现成的日志页 |
| 关于 | `settings_about` | 当前版本、检查更新 |

子页不是底栏页签，**不显示悬浮胶囊**，返回键回设置首页。路由名统一以 `settings_` 开头，底栏选中态靠前缀判断。

**通用设置 vs 模块专属设置**：全局设置页只放**通用**项。模块专属的设置留在各自模块里 ——

| 设置 | 位置 |
| --- | --- |
| 影视源管理、内容过滤（AI / 广告）、自动连播、收藏与历史清理 | 影视页底栏「设置」页签 |
| 阅读偏好、书源管理、书架数据 | 图书页底栏「设置」页签 |
| 学期、作息时间表、课表同步、上课提醒、显示周末 | 课表页右上角「教务账号」 |
| 解析账号、下载清晰度 | 链接解析页底栏「设置」页签 |
| 插件仓库地址与信任模式 | 插件市场页 |

这样同一个开关只存一份，不会出现「改了一处另一处没跟着变」。以前全局设置页里的「自动连播」和影视设置页签里的是同一个值，两处都能改 —— 现在全局页那份删了，只留在影视那边。

> 顺带修了个 bug：插件管理页的「移除」按钮以前没接上宿主方法（`onRemoveExternalPlugin` 一直传的是默认空实现），点了没反应。现在接到 `AppContainer.removeExternalPlugin`。

### 深色主题：中性近黑

深色配色是**中性灰阶**，不带蓝味（之前 `#11131A` 偏冷，配 `#142235` 的玻璃色整体发蓝）：

| 角色 | 值 |
| --- | --- |
| 背景 | `#0D0D0D` |
| 浮层（卡片 / 顶栏） | 比背景亮一档（`#141416` ~ `#1A1A1C`），层次靠**明度**而不是色相 |
| 正文 | `#E6E6E6` |
| 次要文字 | `#9EA0A4` |

阅读页夜间同理：正文、顶栏、底栏统一 `#0D0D0D`（以前正文 `#121212` / 顶栏 `#1D1D1D` 再叠 8dp 投影，正文滚到顶栏下面就出现「分界处不是一个色」的灰线）。现在只留一条 `白色 6%` 的发丝线分隔，投影只在浅色下使用。

系统状态栏 / 导航栏图标也跟随主题：强制深色时即使系统还是浅色，图标也会切成浅色，不会出现深色界面上看不清的黑图标。

### 自定义主题色与背景

设置页「个性化」里可以自选**强调色**和**背景色**：

| 项 | 作用 | 预设 |
| --- | --- | --- |
| 主题色 | 按钮、选中态、图标高亮、背景光晕 | 9 个（含「默认」） |
| 浅色背景 | 浅色模式下的底色 | 8 个（含「默认」） |
| 深色背景 | 深色模式下的底色 | 7 个（含「默认」） |

深浅背景**分开存**：同一个色值在深浅两套里不能通用（浅底配浅字看不清），所以各选各的。

换主题色时，`onPrimary` / `primaryContainer` 这些配套色会按新强调色的明度**重算** —— 浅色强调色不会配出看不清字的按钮；背景色变了，正文对比色（`onBackground`）也跟着深浅重算。背景画布在 `LiquidGlassBackdrop` 上画（自定义背景色会围绕它做一点明暗过渡），所以玻璃控件采样到的还是正确的底色。

### 日志

所有插件通过 PluginLog 写进同一份 filesDir/logs/app.log（256KB 上限、自动脱敏 token/cookie/密码），日志行格式「时间 级别/插件名: 内容」，tag 就是插件名。设置里的「日志」页可按插件筛选，崩溃堆栈作为多行记录完整显示（不会被筛选切断）。


---

## 十六、插件市场

设置 → 插件 → **插件市场**（独立页面，路由 `plugin_market`）。

### 信任模型：sha256 管字节，ed25519 管身份

| 信任方式 | 行为 | 适合 |
| --- | --- | --- |
| 固定密钥 PINNED | 只信任你手动固定的公钥；仓库自述的密钥一律不认 | 高安全要求 |
| 首次信任 TOFU | 第一次访问记住仓库公钥，之后公钥变了直接拒绝加载 | 常规场景（默认） |
| 仅校验 OPEN | 不验签，只校验制品 sha256 | 内网镜像 / 离线包 |

sha256 覆盖**制品字节**（传输与存储完整性），ed25519 覆盖**发布者身份**（这份索引到底是谁发的）。两者互补，不可互相替代。

安装流程固定为：验条目签名 → 下载 → 比 size 与 sha256 → 读入口类 → 落盘。任何一步不过就拒绝安装，不做「部分可用」。

### 仓库长什么样

```
repository.json                          仓库元信息 + 信任锚（发布者公钥）
index.json                               插件索引（所有可安装版本）
packages/<name>/<version>/plugin.apk     制品
```

地址留空 = 随应用打包的**内置仓库副本**（`app/src/main/assets/kotion-repo/`，离线可用、真实签名、真实插件制品）；填 http(s) 地址就是自建仓库，目录结构一样。

**默认地址指向 Gitee 上的公开仓库**（`https://gitee.com/luSJX/kotion-repo/raw/master/`，用户名是 `luSJX`，`luSJX2022` 是昵称）：公开仓库的 raw 链接免鉴权，App 里不需要存任何凭据。远程仓库拉不到时（网络不通、仓库还没建、文件损坏）**先用上次拉取成功的本地索引缓存**（断网也能列出云端插件与版本，装插件仍需联网），没有缓存才**回落到内置示例仓库**，两种情况页面上都会说明；但**信任类失败不回落**——公钥变了就是安全事件，悄悄换个来源只会把问题盖住。缓存存在 `filesDir/kotion/market/repo-cache.json`，只存仓库 repository.json / index.json 的原文，读回来照常重新解析、重新验签。

仓库发布用这个脚本（令牌只从环境变量读，不进命令行、不落盘）：

```bash
# 令牌在 Gitee「设置 → 私人令牌」生成，勾选 projects 权限
GITEE_TOKEN=<令牌> python tools/kotion/tools/publish_gitee.py --owner luSJX --repo kotion-repo --source tools/kotion/examples/market-repo
```

脚本会建仓（公开、默认分支 master）、逐个上传文件，最后**匿名回读一次 raw 链接**，确认 App 侧不用凭据也能拉到。

装完的插件落在 `filesDir/kotion/plugins/<name>.apk` + 同名 `.json` 清单（`{"entries": [入口类]}`），由既有的外置插件装载器接管，宿主随即重建，不用等下次冷启动。

### 签名载荷必须逐字节一致

签名对象是「去掉 `signature` 字段后的规范化 JSON」：键排序、无多余空白、UTF-8。发布侧是 Python 的 `json.dumps(obj, sort_keys=True, separators=(",", ":"), ensure_ascii=False)`，宿主侧是 `core/.../v2/CanonicalJson.kt`。

两端只要差一个字节就永远验不过，所以两边的实现是对齐着写的：键按 **Unicode 码点**排序（Kotlin 默认按 UTF-16 码元排，在补充平面字符上结论会不同）、字符串只转义引号 / 反斜杠 / 控制字符、浮点按 Python 的 `repr` 规则输出（`1.50` → `1.5`，`1e3` → `1000.0`）。

这条不变量由 `core/src/test/resources/golden/repo_vectors.json` 守着：Python 侧算一遍，Kotlin 侧必须算出同样的字节。改规范化逻辑时先重跑：

```bash
python tools/kotion/tools/make_golden_vectors.py
./gradlew :core:test
```

### 代码位置

| 文件 | 作用 |
| --- | --- |
| `core/.../v2/CanonicalJson.kt` | 规范化 JSON（签名载荷） |
| `core/.../v2/Ed25519.kt` | ed25519 验签（RFC 8032 纯 Kotlin 实现） |
| `core/.../v2/RepoIndex.kt` | 索引 / 元信息解析与校验 |
| `core/.../v2/RepoTrust.kt` | 信任模式与验签结论 |
| `core/.../v2/RepoSelect.kt` | 选版（版本范围 / 宿主 API / 清单 AST）与排除原因 |
| `app/.../data/market/MarketService.kt` | 拉取、验签、下载、落盘 |
| `app/.../data/market/MarketStore.kt` | 固定公钥 / TOFU 记忆 / 已安装记录 |
| `app/.../ui/market/PluginMarketScreen.kt` | 市场页 |
| `tools/kotion/tools/build_plugin_artifacts.py` | 插件模块 → classes.dex 制品 |
| `tools/kotion/tools/make_market_repo.py` | 市场仓库索引与签名 |
| `tools/kotion/tools/publish_gitee.py` | 发布到 Gitee（令牌走环境变量） |

选版时被排除的版本会把**原因**带出来（「需要宿主 API 5，当前只有 1」「清单版本 9 不受支持」），而不是只说一句「没有可用版本」。

### 插件不再内置：一律从市场装

插件不再随 App 内置，也不在 App 内显示：

- **插件表是空的**：宿主启动时 `BuiltInPlugins.all()` 返回空列表，插件只有一条来路——插件市场。
  装上以后由外置装载器（`filesDir/kotion/plugins/` + DexClassLoader）加载，工具页与插件管理页
  立刻能看到它。
- **工具页只显示装过的**：倒数日 / 密钥守护 / 快递信息 / 四级词库 / 易校园 / 图书 / 教务 这几个入口，
  没装就不出现在列表里，列表末尾给一个「插件市场」入口。链接解析与影视是 App 自身的一级功能，
  不受插件安装状态影响；**教务也已插件化**，装上「教务」插件后工具页才出现该入口。
- **路由本来就只认注册表**：`kotion.tool(id)` 有页面工厂才进插件页，没有就落「插件未启用」占位页，
  这套机制现在成了插件的开关。

一个容易踩的坑，顺手补上了：插件模块的出网 DNS 与日志出口以前是在插件 `setup()` 里接的
（内置时自然接上）。插件改成从市场安装后，`setup` 由外置装载器触发，构造器只能是无参的，
拿不到宿主实例，出网会悄悄退回系统 DNS、日志也不进框架日志。所以宿主在装载完成后统一覆盖一次
这些钩子（`KotionBootstrap.installHostHooks`），两种加载方式行为一致。

还有一个连带影响：图书插件要用应用上下文读本地书架，内置时宿主直接 `new` 得出 Context，
市场装进来的插件只能走无参构造，少了 Context 就注册不出工具条目。外置装载器因此改成
「优先 (Context) 构造器，再退回无参构造」。

### 市场仓库：内置插件打成真制品发出去

仓库有两个，角色不同：

| 目录 | 角色 | 内容 |
| --- | --- | --- |
| `tools/kotion/examples/repo/` | CLI 与单测用的**演示仓库** | 占位制品的演示插件（演示下载 → 验签 → 落盘链路） |
| `tools/kotion/examples/market-repo/` | 对外的**市场仓库**（Gitee） | 内置插件打的**真实 dex 制品**；同时是 App 内置仓库的来源 |

制品不是 APK 套 APK，而是宿主真正能装载的形态：一个 zip，根目录两个文件。

```
classes.dex      插件字节码
manifest.json    插件清单（entry.class 指向实现 KotionPlugin 的类）
```

打包链路是两段：

```bash
# 1) 插件模块的 AAR → classes.dex → plugin.apk（zip，确定性打包）
python tools/kotion/tools/build_plugin_artifacts.py

# 2) 制品清单 → index.json（索引级 + 条目级签名）与 repository.json
python tools/kotion/tools/make_market_repo.py
```

第一段用的是 **AGP 自带的 R8**（`com.android.tools.r8.D8`），不是 SDK 里的 `d8`：SDK 那份的 R8 版本偏旧，遇到项目当前的 Kotlin 会刷一堆 `malformed kotlin.Metadata` 警告；AGP 自带的那份与构建宿主用的是同一个，产物口径一致。第二段用 `make_market_repo.py`。

目前上架 7 个：倒数日、密钥守护、快递信息、四级词库、易校园、图书、**教务**（插件 id = `jw`，工具 id = `academic`）。**影视没有单独的插件条目**：它是 App 自身的一级功能（页面与数据层在宿主里），市场只发布以「工具」形态存在的插件。

两个已知的事实，说在前面免得误会：

- 插件模块的代码目前仍然编在宿主 APK 里（教务 / 图书 / 影视的数据层与页面被 App 直接引用，倒数日小组件与四级词库的 assets 也依赖它们）。**注册与分发**已经走市场：插件不再内置启用，工具页只显示装过的。真要把字节码也从包里摘出去，得先把宿主对这些包的直接依赖拆掉（教务的课表同步、影视的播放器、图书的书架都直接用它们），那是另一件事。
  教务插件化之后多了一条硬约束：`:plugin-jw` 不能反向依赖 `:app`，所以宿主的数据与导航以**桥接口**（`AcademicHost`）交给插件，插件在组合期通过 `academicHostBridge` 拿到实现——依赖方向始终是单向的 `app → plugin-jw`。
- 装上市场版本后，`DexClassLoader` 是 **parent-first**，入口类会解析到宿主里那份同名类，所以功能与内置版一致。

### 仓库规范里的一个扩展：entries

版本条目多了一个可选字段 `entries`（外置插件入口类全限定名）。留空时宿主从制品包内的 `manifest.json` 读 `entry.class`；显式写上则对裸 `.dex` 制品也管用。这个字段同样被签名覆盖，改了签名就失效。


---

*影视与在线图书的内容均来自第三方公开接口，本项目不存储、不转码、不代理任何内容，仅供学习交流。*
