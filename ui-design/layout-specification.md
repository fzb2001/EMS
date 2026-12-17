# EMS 布局规范（Layout Specification）

> 适用对象：PC 管理后台（`ems-web/src/layout/MainLayout.vue` 与各页面根容器）
> 版本：V1.1 ｜ 更新日期：2026-12-17
> 相关：`design-system.md`（所有尺寸与颜色均引用其中的 token）

---

## 1. 整体框架

采用经典「左侧固定导航 + 右侧上下分层」的后台布局，对应 `MainLayout.vue`：

```
┌──────────┬──────────────────────────────────────────────┐
│          │  Header  60px  面包屑 / 通知 / 用户           │
│  Aside   ├──────────────────────────────────────────────┤
│  224px   │  Main  内容区（浅灰背景，独立纵向滚动）        │
│ (68px收) │    └── page-container（统一内边距）           │
│          │          └── 卡片 / 栅格 / 表格               │
└──────────┴──────────────────────────────────────────────┘
```

| 容器 | 关键样式 | 说明 |
| --- | --- | --- |
| `.app-layout` | `height:100vh; min-width:1280px` | 整屏布局，低于 1280px 出现横向滚动 |
| `.app-body` | `min-width:0; height:100vh` | 防止内容撑破右侧区域 |
| `.app-main` | `padding:0; background:var(--ems-bg); overflow-y:auto` | 只有内容区滚动，侧栏与顶栏固定 |
| `.app-header` | `height:60px; padding:0 20px; background:var(--ems-surface)` | 底边 1px `--ems-border-light` |

---

## 2. 侧边导航栏（Aside）

### 2.1 尺寸与状态

| 属性 | 展开态 | 收起态 |
| --- | --- | --- |
| 宽度 | `224px` | `68px` |
| 切换方式 | 顶栏左侧折叠按钮（`Fold` / `Expand` 图标） | 同左 |
| 过渡 | `transition: width var(--ems-transition)` | 菜单 `collapse-transition=false` |

- 背景：`--ems-nav-bg`（深海军蓝），与浅灰内容区形成强对比。
- 品牌区（`.brand`）：高度 `60px`，`padding:0 16px`，底部 1px `--ems-nav-divider`；展开时显示「EMS」渐变 Logo（36×36，圆角 9px）、中文标题（15px/600）与英文副标（9px）；收起时仅保留 Logo。
- 底部版本区（`.aside-footer`）：`padding:10px 16px`，11px，颜色透明度 32%；收起时仅显示「EMS」。

### 2.2 菜单

- 菜单区 `.app-menu`：`flex:1; padding:8px 0; overflow-y:auto`，`border-right:none`。
- 菜单项与分组标题：高度 `42px`、`line-height:42px`、`margin:3px 8px`、圆角 `--ems-radius-sm`、图标 17px；颜色 `--ems-nav-text`。
- 悬停：背景 `--ems-nav-hover`，文字 `--ems-nav-text-hover`。
- 选中：背景 `--ems-nav-active-bg`、文字 `--ems-nav-active-text`、字重 600；左侧 3px 高亮竖条（`#60a5fa`，上下内缩 11px）；收起态隐藏该竖条。
- 二级菜单项：`padding-left:44px`；收起态由 Element Plus 以浮层形式展示，背景继承 `--ems-nav-bg`。
- 分组展开：默认展开所有含子项的分组（`default-openeds`）；**不使用** `unique-opened`（与多分组默认展开冲突）。
- 图标与路由：菜单项来自 `src/config/menus.ts`，按角色过滤；图标由 `iconMap` 映射，路由跳转使用 `el-menu` 的 `router` 模式。
- 详情页高亮：设备详情高亮「设备管理」，工单详情高亮「工单查询 / 我的工单」。

---

## 3. 顶部导航栏（Header）

- 高度 `60px`，白底（`--ems-surface`），底边 1px `--ems-border-light`，左右内边距 `20px`。
- 左侧区域：折叠按钮（32×32，悬停底色 `--ems-surface-hover`、图标变主色）→ 1×18px 分隔线 → 面包屑。
- 面包屑：字号 `--ems-text-sm`，分隔符 `/`；首项前带首页图标（主色）；层级来源 `resolveBreadcrumb()`，详情页有专门映射（首页 / 设备台账 / 设备详情 等）。
- 右侧区域：通知铃铛（未读角标，最大 99）→ 分隔线 → 用户下拉（头像 32px、姓名、生产主管标签、角色、箭头）。
- 通知抽屉：右侧 `400px`，含「仅看未读」开关、「全部已读」、通知列表、加载更多；点击通知按 `refType` 跳转到工单详情或补充报修列表。

---

## 4. 内容区域（Main）

### 4.1 页面容器

- 根容器统一为 `<div class="page-container">`：`padding: 20px 24px 24px`（`--ems-space-5 / 6`），`min-width:0`。
- 页面首元素统一为 `PageHeader`：标题 20px/600、描述 13px 次要色、左侧 3×22px 渐变强调条；页面级操作按钮置于标题右侧。
- `PageHeader` 之后是内容卡片或统计栅格；卡片间距 `--ems-space-4`（16px）。
- 页面切换使用 `fade` 过渡（0.16s），`:key="route.fullPath"`。

### 4.2 标准页面结构

```
page-container
├── PageHeader（标题 + 描述 + 页面级操作）
├── [可选] 只读提示 el-alert / 统计卡片栅格
├── el.card（shadow="never"）
│   ├── SearchPanel / .filter-form（筛选区）
│   ├── el-table（数据区）
│   └── el-pagination（右对齐，margin-top 16px）
└── [可选] 弹窗 el-dialog
```

- 筛选区与表格同处一张卡片内，卡片左右内边距 `20px`，筛选区高度由内容决定，不设固定高度。
- 卡片统一 `border:1px solid var(--ems-border)`、`radius:10px`、`shadow-card`；卡片头 `padding:16px 20px`，卡片体 `padding:20px`。
- 统计卡/分类卡等可点击卡片：悬停加 `shadow-hover`，禁止无意义的大面积留白。

### 4.3 响应式约定

| 视口宽度 | 处理 |
| --- | --- |
| ≥ 1600px | 统计卡 4 列；分类卡 3 列（`minmax(340px,1fr)` 自动填充） |
| 1280–1400px | 统计卡 2 列；分类卡 2 列；页面描述限制最大宽度 620px |
| < 1280px | 整页横向滚动（`min-width:1280px`），保证表格可读，不做移动断点适配 |

> H5 报修端（`/h5/**`）使用独立布局，不套用 `MainLayout`，不在本规范范围内。

---

## 5. 层级与交互约定

- 侧栏、顶栏固定，内容区独立滚动；弹出层（下拉、气泡、抽屉、弹窗）由 Element Plus 管理 `z-index`。
- 侧栏收起状态由组件本地 `ref` 维护，不做持久化，刷新后恢复展开。
- 面包屑与菜单、路由三者权限同源（`config/menus.ts`），不得在布局层硬编码路由判断以外的权限逻辑。
