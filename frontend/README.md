# CloudCompare Web Frontend (Webpack + Vue 3 + Element Plus)

## 1. 项目作用

本项目是一个点云可视化与处理前端工作台，目标是提供类似 CloudCompare 的 Web 交互体验，覆盖：

- 点云文件上传、分片传输、进度追踪
- Potree 点云渲染与视图交互
- 场景树管理、属性编辑、日志追踪
- 算法任务参数配置、提交、进度订阅

当前仓库是前端实现，算法本体和文件处理需要后端 API 支持。

## 2. 技术栈

| 类别 | 技术 | 用途 |
| --- | --- | --- |
| 前端框架 | Vue 3 (`script setup`) | 组件化 UI 与响应式状态 |
| 构建工具 | Webpack 5 + webpack-dev-server | 本地开发与生产构建 |
| UI 组件库 | Element Plus + @element-plus/icons-vue | 表单、布局、弹窗、树、时间线 |
| 状态管理 | Pinia | 用户、项目、视图、任务、设置状态 |
| 渲染引擎 | Potree 1.8.x + Three.js | 点云渲染与辅助图层 |
| 快捷键 | Mousetrap | 全局快捷键绑定 |
| 文件哈希 | spark-md5 | 上传前文件 MD5 预检 |
| 语言 | TypeScript | 类型约束 |
| 样式 | CSS Variables + PostCSS + Sass Loader | 主题与样式体系 |

## 3. 五分化页面架构

- 顶部导航栏（64px）
  - 左：Logo + 品牌名
  - 中：文件/视图/工具/分析/帮助
  - 右：通知、主题切换、全屏、用户菜单
- 左侧控制面板（280px，可折叠 64px）
  - 数据管理（上传/导出/保存/最近文件）
  - 视图控制（移动物体、框选、前后左右顶底、适应窗口等）
  - 算法工具（滤波/分割/配准）
- 中央可视化区（自适应）
  - Potree 主渲染层
  - HUD 信息层
  - 框选交互层
- 右侧信息面板（300px）
  - 场景树、属性、日志
- 底部状态栏（32px）
  - 当前模式、实时坐标、网络状态/版本

## 4. 本地运行

### 4.1 环境要求

- Node.js 18+
- npm 9+

### 4.2 安装依赖

```bash
npm install
```

### 4.3 启动开发环境

```bash
npm run dev
```

默认地址：`http://localhost:5173`

### 4.4 生产构建

```bash
npm run build
```

### 4.5 类型检查

```bash
npm run typecheck
```

## 5. Potree 本地资源要求

项目通过 `webpack-dev-server` 把本地目录映射到 `/potree`：

- 本地目录：`Potree/Potree_1.8.2`
- 映射地址：`/potree`
- 配置位置：`webpack.config.js` -> `devServer.static`

`public/index.html` 已加载 Potree 依赖脚本（如 `proj4`、`BinaryHeap`、`TWEEN` 等）。

## 6. 后端接口（联调重点）

### 6.1 上传模块

- `POST /api/pointclouds/init`
- `PUT /api/pointclouds/{taskId}/chunks`
- `POST /api/pointclouds/{taskId}/complete`
- `GET /api/pointclouds/{id}/status/stream`（SSE）
- `GET /api/pointclouds/{id}/status`（轮询兜底）

### 6.2 算法模块

- `GET /api/algorithms`
- `POST /api/algorithms/{type}/execute`
- `WS /ws/tasks/{taskId}`（优先）
- `GET /api/tasks/{taskId}/status`（轮询兜底）

说明：当前前端使用相对路径，默认请求同源（本地开发即 `http://localhost:5173`）。若后端在其他端口，需要配置 `devServer.proxy`。

## 7. 如何使用（操作流程）

1. 启动前端：`npm run dev`
2. 打开页面后，从左侧“点击或拖拽上传”导入点云
3. 在“视图控制”中选择“移动物体”或“框选”
4. 使用“前/后/左/右/顶/底”切换预设视角
5. 通过“适应窗口 / 视图重置 / 截图保存”进行观察与导出
6. 在“算法工具”展开分组，打开参数弹窗并提交算法
7. 在右侧“日志”查看任务与系统消息

## 8. 按钮与算法映射

### 8.1 左侧算法按钮（真正对应算法 type）

| 分组 | 按钮文案 | 算法 type | 主要参数（前端表单） | 请求接口 |
| --- | --- | --- | --- | --- |
| 滤波 | 统计滤波 | `statistical_filter` | `meanK`, `stddev` | `POST /api/algorithms/statistical_filter/execute` |
| 滤波 | 体素下采样 | `voxel_downsample` | `leafSize`, `mode` | `POST /api/algorithms/voxel_downsample/execute` |
| 滤波 | 半径滤波 | `radius_filter` | `radius`, `minNeighbors` | `POST /api/algorithms/radius_filter/execute` |
| 分割 | 区域生长 | `region_growing` | `smoothThreshold`, `curvatureThreshold` | `POST /api/algorithms/region_growing/execute` |
| 分割 | 欧氏聚类 | `euclidean_cluster` | `tolerance`, `minSize` | `POST /api/algorithms/euclidean_cluster/execute` |
| 分割 | 平面检测 | `plane_detect` | `distanceThreshold`, `maxIterations` | `POST /api/algorithms/plane_detect/execute` |
| 配准 | ICP精配准 | `icp_registration` | `maxIterations`, `fitnessThreshold` | `POST /api/algorithms/icp_registration/execute` |
| 配准 | 特征粗配准 | `feature_registration` | `featureRadius`, `useRansac` | `POST /api/algorithms/feature_registration/execute` |
| 配准 | 全局配准 | `global_registration` | `voxelSize`, `maxCorrDistance` | `POST /api/algorithms/global_registration/execute` |

### 8.2 其他主要按钮（非算法）

| 区域 | 按钮/菜单 | 当前行为 |
| --- | --- | --- |
| 顶部左 | Logo 区 | 触发 `file:new-project` 菜单命令 |
| 顶部中 | 文件 -> 打开文件/导入数据 | 触发文件选择（上传入口） |
| 顶部中 | 文件 -> 保存 | 保存项目快照（前端会话日志） |
| 顶部中 | 文件 -> 撤销/重做 | 调用命令历史（50 步） |
| 顶部中 | 视图 -> 背景黑/白/灰 | 切换视图背景 |
| 顶部中 | 视图 -> 布局单/双/四 | 更新布局状态（UI 级） |
| 顶部中 | 视图 -> 着色模式 | 更新着色模式状态 |
| 顶部右 | 通知铃铛 | 清空通知角标 |
| 顶部右 | 主题切换 | 明暗主题切换 |
| 顶部右 | 全屏 | 浏览器全屏切换 |
| 左侧 | 点击或拖拽上传 | 文件上传（5MB 分片 + MD5） |
| 左侧 | 导出数据 | 记录导出请求（当前为前端占位） |
| 左侧 | 保存项目 | 记录会话保存 |
| 左侧 | 移动物体 | 设置导航模式为 `orbit` |
| 左侧 | 框选 | 启用框选层并执行采样命中统计 |
| 左侧 | 前/后/左/右/顶/底 | 切换 Potree 预设视角 |
| 左侧 | 适应窗口 | `fitToScreen()` |
| 左侧 | 视图重置 | 重置视图到初始位置 |
| 左侧 | 截图保存 | 导出当前画布 PNG |
| 右侧场景树 | 可见性开关 | 切换节点可见性（支持撤销重做） |
| 右侧场景树右键 | 重命名 | 修改节点名称 |
| 右侧场景树右键 | 复制/删除/导出 | 当前为日志或占位行为 |
| 右侧场景树右键 | 属性 | 切换到属性页签 |
| 右侧场景树右键 | 聚焦 | 触发视图聚焦 |

## 9. 快捷键（默认）

- `Ctrl/Cmd + O`：打开文件
- `Ctrl/Cmd + S`：保存项目
- `Ctrl/Cmd + Z`：撤销
- `Ctrl/Cmd + Y`：重做
- `F`：适应窗口
- `R`：重置视图
- `1`：旋转模式（orbit）
- `2`：平移模式（pan）
- `3`：缩放模式（zoom）
- `4`：框选模式（box）

## 10. 当前状态与已知说明

- 该仓库已完成前端架构与交互骨架。
- 算法执行依赖后端；没有后端时只能看到前端流程，任务不会真正处理点云。
- 顶部“工具/分析/帮助”中的部分菜单项当前仍是占位命令（未接业务处理）。

## 11. 建议联调顺序

1. 先打通上传 API（分片 + 状态流）
2. 再打通算法任务 API（提交 + WS/SSE/轮询）
3. 最后把算法结果（新点云 ID、变换矩阵、统计报告）回灌到场景树与属性面板
