# EMS 设计系统（Design System）

> 适用对象：设备维修管理系统 PC 管理后台（`ems-web/`）
> 版本：V1.1 ｜ 更新日期：2026-12-17
> **唯一数据源**：`ems-web/src/styles/tokens.css`。所有设计变量集中定义于此，页面与组件只允许引用变量，禁止硬编码颜色、间距、圆角数值。
> Element Plus 组件库的主题变量在同一文件中被统一覆盖，因此业务代码无需再逐个覆盖组件样式。

---

## 1. 设计原则

1. **克制**：主色只用于关键操作与强调，状态色只在表达业务状态时出现，避免高饱和颜色同屏堆叠。
2. **一致**：同类元素（卡片、标签、按钮、表格）在所有页面使用同一套变量与组件。
3. **层级清晰**：通过字号、字重、颜色深浅与留白建立信息层级，而非依赖边框与背景色块。
4. **Token 驱动**：任何视觉调整优先改变量，不逐页改样式。

---

## 2. 色彩体系

### 2.1 品牌主色（Primary）

企业级现代蓝，用于主按钮、选中态、链接强调、图表主序列、关键数据。

| 用途 | CSS 变量 | 色值 |
| --- | --- | --- |
| 主色 | `--ems-primary` | `#2563eb` |
| 悬停 | `--ems-primary-hover` | `#1d4ed8` |
| 按下 | `--ems-primary-active` | `#1e40af` |
| 浅背景 | `--ems-primary-soft` | `#eff6ff` |
| 浅边框 | `--ems-primary-border` | `#bfdbfe` |

### 2.2 导航色（Navigation）

深海军蓝，仅用于左侧导航栏；与浅灰内容区形成明确对比。

| 用途 | CSS 变量 | 色值 |
| --- | --- | --- |
| 导航背景 | `--ems-nav-bg` | `#0c1e38` |
| 子菜单背景 | `--ems-nav-sub-bg` | `#09172c` |
| 常规文字 | `--ems-nav-text` | `#a7b6cd` |
| 悬停文字 | `--ems-nav-text-hover` | `#ffffff` |
| 选中背景 | `--ems-nav-active-bg` | `#17375f` |
| 选中文字 | `--ems-nav-active-text` | `#ffffff` |
| 分隔线 | `--ems-nav-divider` | `rgba(255,255,255,.09)` |
| 悬停底色 | `--ems-nav-hover` | `rgba(255,255,255,.07)` |

### 2.3 中性色：表面、文本、边框

| 分类 | 用途 | CSS 变量 | 色值 |
| --- | --- | --- | --- |
| 表面 | 页面背景 | `--ems-bg` | `#f4f6fa` |
| 表面 | 卡片 / 内容区 | `--ems-surface` | `#ffffff` |
| 表面 | 次级区块 / 表头 | `--ems-surface-alt` | `#f8fafc` |
| 表面 | 悬停底色 | `--ems-surface-hover` | `#f1f5f9` |
| 文本 | 主要文字 / 标题 | `--ems-text` | `#1e293b` |
| 文本 | 次要文字 / 标签 | `--ems-text-secondary` | `#475569` |
| 文本 | 辅助 / 占位 / 时间 | `--ems-text-muted` | `#94a3b8` |
| 文本 | 反色文字 | `--ems-text-inverse` | `#ffffff` |
| 边框 | 常规边框 | `--ems-border` | `#e2e8f0` |
| 边框 | 浅边框 / 表头分隔 | `--ems-border-light` | `#eef2f7` |
| 边框 | 极浅分隔线 | `--ems-divider` | `#f1f5f9` |

### 2.4 状态色（Status）

每个状态色提供「主色 / 浅背景 / 浅边框」三档，供状态标签（Badge）与提示信息配套使用。语义固定，不得挪作他用。

| 语义 | 主色变量 / 色值 | 浅背景变量 / 色值 | 浅边框变量 / 色值 |
| --- | --- | --- | --- |
| 正常 / 成功 | `--ems-success` `#16a34a` | `--ems-success-soft` `#dcfce7` | `--ems-success-border` `#bbf7d0` |
| 警告 / 待处理 | `--ems-warning` `#d97706` | `--ems-warning-soft` `#fef3c7` | `--ems-warning-border` `#fde68a` |
| 故障 / 危险 | `--ems-danger` `#dc2626` | `--ems-danger-soft` `#fee2e2` | `--ems-danger-border` `#fecaca` |
| 信息 / 已派工 | `--ems-info` `#0284c7` | `--ems-info-soft` `#e0f2fe` | `--ems-info-border` `#bae6fd` |
| 中性 / 停用 | `--ems-neutral` `#64748b` | `--ems-neutral-soft` `#f1f5f9` | `--ems-neutral-border` `#e2e8f0` |

**业务状态映射（统一由 `StatusTag` 组件处理，禁止各页面自行判断配色）：**

| 业务域 | 状态值 → 语义 |
| --- | --- |
| 设备状态 | `RUNNING`→成功，`MAINTENANCE`→警告，`STOPPED`→中性，`SCRAPPED`→危险 |
| 工单状态 | `PENDING`→危险，`ASSIGNED`→信息，`IN_PROGRESS`→主色，`WAITING_CONFIRM`→警告，`CLOSED`→成功，`CANCELLED`→中性 |
| 优先级 | `URGENT`→危险，`NORMAL`→主色，`LOW`→中性 |
| 补充报修 | `PENDING_APPROVAL`→警告，`MERGED`→成功，`REJECTED`→危险，`WITHDRAWN`/`INVALID`→中性 |
| PM 计划 | `ACTIVE`→成功，`SUSPENDED`→警告，`DISABLED`→中性 |

> 注意：本系统为工业管理平台，"故障/停机/报废"用红色、"运行中"用绿色，符合通用工业监控语义；与股票行情的红涨绿跌约定无关。

### 2.5 Element Plus 主题映射

`tokens.css` 已将 Element Plus 变量映射到上述 token，业务代码直接使用 Element Plus 组件即可获得一致外观：

| Element Plus 变量 | 映射来源 |
| --- | --- |
| `--el-color-primary` 及 light-3/5/7/8/9、dark-2 | 品牌主色梯阶 |
| `--el-color-success / warning / danger / info` 及梯阶 | 对应状态色 |
| `--el-font-family` / `--el-font-size-base` | `--ems-font` / `--ems-text-base` |
| `--el-text-color-primary / regular / secondary / placeholder` | 文本色阶 |
| `--el-bg-color` / `--el-bg-color-page` | 表面色 |
| `--el-border-color` 系列 | 边框色阶 |
| `--el-border-radius-base / small / round` | 圆角刻度 |
| `--el-box-shadow-light` | `--ems-shadow-card` |

---

## 3. 字体（Typography）

### 3.1 字体族

```css
--ems-font: -apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC',
            'Microsoft YaHei', 'Helvetica Neue', Arial, sans-serif;
--ems-font-mono: 'SFMono-Regular', Consolas, 'Liberation Mono', Menlo, monospace;
```

- 正文、标题、数字统一使用 `--ems-font`（系统字体栈，无需加载 Web Font）。
- 设备编号、分类编码、位置编码等**代码型标识**使用 `--ems-font-mono`，便于逐字符辨识。

### 3.2 字号阶梯

| 层级 | CSS 变量 | 字号 | 典型用途 |
| --- | --- | --- | --- |
| XS | `--ems-text-xs` | 12px | 辅助说明、编码、标签、表头次要信息 |
| SM | `--ems-text-sm` | 13px | 页面描述、表格正文、次要文本 |
| Base | `--ems-text-base` | 14px | 正文默认、表单、按钮、节点名称 |
| LG | `--ems-text-lg` | 16px | 弹窗标题、卡片标题、区块标题 |
| XL | `--ems-text-xl` | 20px | 页面标题（`PageHeader`）、统计数字、卡片大数字 |
| 2XL | `--ems-text-2xl` | 26px | 工作台待办大数字 |

### 3.3 字重与行高

- 字重：正文 `400`；次要标题/表单标签/按钮 `500`；页面标题、卡片标题、关键数字 `600~700`。
- 行高：正文与描述 `1.5~1.7`；单行文本（表格单元格、标签）使用组件默认行高；大数字用 `1.2`。

---

## 4. 间距（Spacing）

采用 4px 基准的 8 级刻度。组件内间距优先使用下表变量，跨区块留白使用 `space-5/6/8`。

| 变量 | 数值 | 典型用途 |
| --- | --- | --- |
| `--ems-space-1` | 4px | 图标与文字、按钮组内的最小间隙 |
| `--ems-space-2` | 8px | 标签内部、紧凑元素间距 |
| `--ems-space-3` | 12px | 表单项间距、卡片内小间距 |
| `--ems-space-4` | 16px | 卡片内边距、筛选区内边距、栅格间距 |
| `--ems-space-5` | 20px | 卡片头/弹窗头内边距、页面左右边距 |
| `--ems-space-6` | 24px | 页面底部留白、弹窗外边距 |
| `--ems-space-8` | 32px | 大区块分隔 |
| `--ems-space-10` | 40px | 特殊大留白（谨慎使用） |

**留白原则**：页面内容区不要出现无业务意义的固定高度或大片空白；空数据时使用统一空状态组件填充，而不是撑高容器。

---

## 5. 圆角（Radius）

| 变量 | 数值 | 典型用途 |
| --- | --- | --- |
| `--ems-radius-xs` | 4px | 状态标签、小 chip、编码 chip |
| `--ems-radius-sm` | 6px | 按钮、输入框、菜单项、小图标底板 |
| `--ems-radius-md` | 10px | 内容卡片、筛选面板、统计卡、分类卡 |
| `--ems-radius-lg` | 14px | 弹窗、消息框 |
| `--ems-radius-pill` | 999px | 胶囊状态标签、头像、圆点 |

---

## 6. 阴影（Shadow）

| 变量 | 定义 | 使用场景 |
| --- | --- | --- |
| `--ems-shadow-card` | `0 1px 2px rgba(15,23,42,.04), 0 1px 3px rgba(15,23,42,.03)` | 静态卡片、筛选面板、表格容器（默认） |
| `--ems-shadow-hover` | `0 8px 24px rgba(15,23,42,.1)` | 可点击卡片的悬停态（工作台待办、快捷入口、分类卡） |
| `--ems-shadow-pop` | `0 12px 32px rgba(15,23,42,.16)` | 弹窗、浮层 |

> 阴影表达层级而非装饰；同一屏内出现的阴影层级不宜超过两级。

---

## 7. 动效（Motion）

- 全局过渡变量：`--ems-transition: 0.18s ease`。
- 适用范围：颜色/背景色渐变、菜单选中、按钮悬停、卡片悬停、侧栏展开收起。
- 页面切换：路由过渡 `fade`，`0.16s ease`，`mode="out-in"`。
- 禁止：大面积位移动画、闪烁、长时间循环动画（工业后台需要稳定、可长时间注视）。

---

## 8. 使用规范

**正确做法**

```css
.my-card {
  background: var(--ems-surface);
  border: 1px solid var(--ems-border);
  border-radius: var(--ems-radius-md);
  box-shadow: var(--ems-shadow-card);
  padding: var(--ems-space-4);
  color: var(--ems-text);
}
```

**禁止做法**

- 直接写 `#409eff`、`#f0f2f5`、`16px` 等硬编码值。
- 在页面内重复定义 `card-header / card-title / card-sub` 等公共样式（改用 `PageHeader` 组件）。
- 自行用 `el-tag type` 表达业务状态（改用 `StatusTag` 组件）。
- 新增状态色但不登记到本文档与 `tokens.css`。
