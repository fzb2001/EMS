# EMS 组件规范（Component Specification）

> 适用对象：`ems-web` 的通用组件与 Element Plus 组件使用方式
> 版本：V1.1 ｜ 更新日期：2026-12-17
> 相关：`design-system.md`（变量）、`layout-specification.md`（页面结构）

---

## 1. 通用原则

1. **优先复用**：公共 UI 必须使用 `src/components/` 下组件；禁止在每个页面重复编写 `card-header / card-title / card-sub / filter-form` 等样式。
2. **状态由组件表达**：业务状态一律用 `StatusTag`，不在页面里散落 `el-tag :type` 判断。
3. **Element Plus 开箱即用**：主题已通过 `tokens.css` 覆盖，组件无需再自定义颜色与圆角。
4. **空态与加载态成对出现**：数据区同时提供 `v-loading` 与 `el-empty`，避免空白容器。
5. **可访问性**：图标按钮提供 `aria-label`，交互元素保留 focus 轮廓。

---

## 2. 通用组件

### 2.1 PageHeader（页面标题）

路径：`src/components/PageHeader.vue`

```vue
<PageHeader title="设备管理" description="全厂设备台账，集中查看设备编号、分类、位置与运行状态">
  <el-button type="primary" :icon="Plus">新增设备</el-button>
</PageHeader>
```

| 元素 | 规范 |
| --- | --- |
| 容器 | `flex`，两端对齐，`margin-bottom:16px` |
| 强调条 | 3×22px 渐变（主色→`#60a5fa`），圆角 pill |
| 标题 | 20px / 600，色 `--ems-text` |
| 描述 | 13px，色 `--ems-text-muted`，行高 1.5；≥1400px 时最大宽度 620px |
| 操作区 | 右侧 `flex`，间距 8px；无操作时不渲染 |
| 插槽 | `default`=操作区，`badge`=标题旁补充标签 |

### 2.2 StatusTag（状态标签）

路径：`src/components/StatusTag.vue`

```vue
<StatusTag category="equipment" :value="row.status" :label="row.statusLabel" />
<StatusTag category="workorder" :value="row.status" />
<StatusTag :tone="tone" :value="text" />  <!-- 自定义兜底 -->
```

| 属性 | 说明 |
| --- | --- |
| `category` | `equipment` / `workorder` / `priority` / `supplement` / `pm` / `generic` |
| `value` | 状态 code；由映射表决定 tone 与默认文案 |
| `label` | 可选，后端下发的中文标签优先展示 |
| `tone` | 直接指定语义色，跳过映射 |
| `dot` | 默认 `true`，显示 6px 圆点 |

样式：pill 圆角、12px/500、内边距 `2px 10px`；配色取状态色的主色/浅背景/浅边框三档。映射表见 `design-system.md` §2.4。

### 2.3 SearchPanel（筛选面板）

路径：`src/components/SearchPanel.vue`

```vue
<SearchPanel :model="filters">
  <el-form-item label="关键字"><el-input v-model="filters.keyword" clearable /></el-form-item>
  <template #actions>
    <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
    <el-button :icon="Refresh" @click="onReset">重置</el-button>
  </template>
</SearchPanel>
```

- 白底卡片：1px `--ems-border`、圆角 10px、`shadow-card`、内边距 16px、`margin-bottom:16px`。
- 内部 `el-form inline` 允许换行（`row-gap:8px`），表单项右间距 16px、下间距 0。
- 操作区 `margin-left:auto`，始终靠右；「查询」为主按钮，「重置」为默认按钮。
- 未接入该组件的存量页面使用全局 `.filter-form` 类，外观与此保持一致。

---

## 3. 表格（el-table）

### 3.1 全局规范

| 项 | 规范 |
| --- | --- |
| 容器 | `border stripe`，置于白底卡片内 |
| 表头 | 背景 `--ems-surface-alt`，文字 `--ems-text-secondary`，字重 600，高度 44px |
| 单元格 | 高度 48px，左右 padding 12px，13px 字号 |
| 边框 | `--ems-border-light`；悬停行背景 `--ems-surface-hover` |
| 空数据 | `<template #empty><el-empty description="…" /></template>` |
| 加载 | `v-loading` 绑定在 `el-table` 上 |

### 3.2 列规则

| 列类型 | 规范 |
| --- | --- |
| 编码列（设备编号、工单号等） | `--ems-font-mono`，字重 600，色 `--ems-text-secondary` |
| 名称列 | 字重 600，色 `--ems-text` |
| 路径/长文本列 | `show-overflow-tooltip`，避免换行撑高行高 |
| 状态列 | 居中，`width≈110~120`，内容用 `StatusTag` |
| 数值/时间列 | 右对齐或居中，保持同列一致 |
| 操作列 | `fixed="right"`，宽度按按钮数量（2 个约 150px）；行内按钮用 `link type="primary" size="small"` |
| 空值 | 统一显示 `—`，禁止留空或显示 `null` |

---

## 4. 表单

### 4.1 筛选表单

见 §2.3 `SearchPanel`；存量页面用全局 `.filter-form`，规则相同。输入类组件宽度按内容约定：关键字 170~240px、下拉 110~190px、日期区间 240~260px。

### 4.2 弹窗表单

| 项 | 规范 |
| --- | --- |
| `el-form` | `label-width="90px"`（复杂表单可 100px），`:model` + `:rules` |
| 校验 | 必填项 `required`，格式项用 `pattern`；提交前 `validate().catch(() => false)` |
| 错误提示 | Element Plus 默认红字，位于表单项下方 |
| 输入宽度 | 默认撑满；`el-input-number` 设合理 min/max |
| 不可编辑字段 | `disabled`（如分类编码编辑态）并附 `form-tip` 说明原因 |

### 4.3 表单校验失败约定

- 提交失败时保留弹窗与用户输入，不清空表单。
- 保存成功后关闭弹窗、刷新列表，并按需刷新统计卡片。

---

## 5. 树形组件

### 5.1 位置管理树（三级：厂区 → 车间 → 产线）

路径：`src/views/equipment/LocationView.vue`

| 项 | 规范 |
| --- | --- |
| 组件 | `el-tree`，`node-key="id"`，`default-expand-all`，`expand-on-click-node=false`，`indent=14` |
| 层级展示 | 节点内部从左到右：层级图标（26×26）→ 名称（14px/600）→ 编码 chip（mono，12px）→ 层级标签（pill）→ 下级数 |
| 层级配色 | 厂区=主色、车间=成功色、产线=警告色（图标底板与层级标签一致） |
| 节点行 | 高 44px，`margin:2px 0`，圆角 `--ems-radius-sm`；悬停背景 `--ems-surface-hover` + 1px `--ems-border-light` |
| 连接关系 | 子级容器 `margin-left:18px` + 1px 虚线左边框（`--ems-border`），体现层级包含关系 |
| 操作区 | 右对齐；默认 `opacity:0`，节点悬停时显示；含「新增下级」（仅 level<3）、「编辑」、「删除」 |
| 展开控制 | 工具栏提供「展开全部 / 收起全部」，遍历 `treeRef.store.nodesMap` 设置 `expanded` |
| 层级图例 | 工具栏左侧展示三级图标+名称，帮助识别层级 |
| 只读态 | 管理员视图隐藏全部操作按钮 |

### 5.2 设备分类卡片（层级卡片）

路径：`src/views/equipment/CategoryView.vue` + `components/CategoryCard.vue`

| 项 | 规范 |
| --- | --- |
| 布局 | 顶层卡片网格 `repeat(auto-fill, minmax(340px,1fr))`，间距 16px |
| 顶层卡片 | 白底、1px `--ems-border`、圆角 10px、`shadow-card`；悬停边框变主色浅边 + `shadow-hover` |
| 子级卡片 | 递归渲染；`--ems-surface-alt` 背景、虚线边框、内边距 12px，左侧 2px 主色浅边连接 |
| 卡片内容 | 图标（38×38 主色浅底）+ 名称 + 编码 + 排序；右侧「N 台设备」大数字 |
| 编码示例 | 浅底行展示 `EQ-{code}-0001`，使用 `--ems-font-mono` |
| 操作区 | 底部右对齐：「新增下级 / 编辑 / 删除」link 按钮 |
| 数据来源 | 设备数量来自 `pageEquipments({categoryId})` 的 `total`，禁止模拟数据 |
| 汇总条 | 卡片上方展示分类总数与已分类设备总数，数字用主色 |

---

## 6. 按钮

| 层级 | 用法 | 样式 |
| --- | --- | --- |
| 主按钮 `type="primary"` | 页面主操作（新增、保存、查询）、唯一推荐动作 | 主色实心，字重 500 |
| 默认按钮 | 次要操作（重置、取消、关闭、刷新、导出） | 白底 + `--ems-border` |
| 危险按钮 `type="danger"` | 删除、驳回、报废等不可逆操作；表格内用 `link` 变体 | 危险色 |
| 成功按钮 `type="success"` | 接单、确认关闭、恢复运行 | 成功色 |
| 文字按钮 `link type="primary" size="small"` | 表格操作列、卡片操作区 | 无边框，紧凑 padding |
| 图标按钮 `text circle` | 顶栏通知等纯图标入口 | 需 `aria-label` |

- 同一操作区主按钮原则上不超过一个；危险操作需 `ElMessageBox.confirm` 二次确认。
- 按钮一律 `font-weight:500`；圆角继承 `--el-border-radius-base`。

---

## 7. 分页器

- 位置：卡片底部右对齐，`margin-top:16px`。
- 配置：`background`，`layout="total, sizes, prev, pager, next"`，`page-sizes=[10,20,50]`。
- 切换页码/页大小后重置到第一页并重新请求（由各页面的 `onSearch / onSizeChange` 保证）。

---

## 8. 弹窗（el-dialog）

| 项 | 规范 |
| --- | --- |
| 宽度 | 简单表单 480px，标准表单 500px，内容较多 600~800px |
| 圆角/阴影 | `--ems-radius-lg` / `--ems-shadow-pop` |
| 头部 | `padding:20px 24px 16px`，底部分隔线；标题 16px/600 |
| 主体 | `padding:24px` |
| 底部 | `padding:16px 24px`，顶部分隔线；「取消」在前、「保存」在后 |
| 销毁 | `destroy-on-close`，避免残留校验状态 |
| 确认框 | `ElMessageBox.confirm`，危险操作 `type:'warning'` 并给出后果说明 |

---

## 9. 空状态与加载状态

- 空状态统一 `el-empty`，`description` 写明业务含义与下一步操作，如「暂无设备分类，请先新增分类」。
- 数据容器设置合理 `min-height`（树/卡片区约 240px），避免加载前后高度跳动。
- 加载态用 `v-loading` 包裹对应数据区（表格、树、卡片栅格），而非整页遮罩。
- 统计/计数类组件在加载期间显示 `—`，加载完成后显示真实数值。

---

## 10. 其他

- **通知抽屉**：右侧 400px；未读加粗与小圆点，时间右对齐；底部「加载更多」显示 `已加载/总数`。
- **工作台卡片**：待办数字 26~28px/700，正数且需警示时用危险色；快捷入口卡含图标、标签、标题、描述，悬停加 `shadow-hover`。
- **标签/徽章**：非业务状态的普通标记（如「预防性维护」「生产主管」）可用 `el-tag`，使用浅色 `effect="plain"`；业务状态必须用 `StatusTag`。
