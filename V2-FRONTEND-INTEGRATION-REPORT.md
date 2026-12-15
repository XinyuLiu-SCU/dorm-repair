# V2.0 Final 前端功能修复与全栈联调报告

2026-12-02。完成本轮功能接入和联调，等待人工最终审核。**最终交付保留队友原版UI：所有原CSS、Vue style块和原内联样式与c54f487一致。** 按用户中途指令撤回了视觉实验，不再更换主题、字体、布局或重做页面。

## 基线与运行

- 独立分支integration/v2-final-review，后端HEAD仍为8b278ca；仅引入队友c54f487的frontend目录并加功能补丁，未合并其旧后端。
- 两份原工作树保持干净；master、队友分支及历史标签未修改。本轮未提交或推送，改动留在独立工作树供审核。
- 前端http://127.0.0.1:5192，隔离V2后端127.0.0.1:18081；原5173、8080、18080进程保持。
- 修改前登录遇CORS 403，获用户明确授权后仅追加本机5192来源；原V2 JWT密钥保留，重启前Token立即验证仍有效。未修改后端业务代码、表、权限、正式库及正式密钥。
- 重启隔离环境时沿用自己的原安全凭据，额外设置 `$env:CORS_ORIGINS='http://localhost:5173,http://127.0.0.1:5192'`；不在文档中重新生成或披露密钥。

## 功能修复

1. 不完整草稿可保存；正式提交仍取明确完整修订并由后端重新验证。常用项目来自真实API，无人值守仅记录本单意愿，默认关闭且不授予入室授权。
2. 历史修订读取不可变版本，图片严格按draftId/revisionNo授权读取，显示当前查看版号；旧图移除只影响下一修订，不删除历史绑定。
3. 已有与新增合计6张；上传成功后保存失败保留可重试ID，避免重复上传；显式取消只处理确认STAGED的文件，BOUND不会删除。无法确认提交结果时保守提示检查已有资料。
4. 材料名称和正数量通过真实materials字段提交；根据RESULT_SUBMITTED事件的recordId及round关联到维修记录。修复数量控件min/step导致浏览器原生校验阻断的问题。
5. 地址编辑用既有空间级联API；草稿/地址使用服务端分页，修订和材料事件按需继续读取；取消看板逐单详情预加载，设施树按展开，日历按明确工单页获取，未加载的数据不当作“无预约”。
6. 保留原BPMN Viewer、评分图、权限矩阵和日历，补工作流功能入口与实际多轮事件记录；纠正前200条截断文案和绿色图例，不伪造完整路径。
7. 推荐之外可人工输入合法维修人员，仍由后端校验；无候选显示真实原因，不产生假派单。401真实退出、503不清空有效会话、409刷新且不自动覆盖用户编辑，按钮复用现有busy防重复。

## 实际测试

前端lint、build通过（保留大bundle警告）。Playwright使用真实Microsoft Edge，真实登录四种权限身份，真实Vue页面和V2数据库/引擎；没有用API成功响应替代页面操作。只在隔离库使用SYNTHETIC资料。部分排班/授权夹具设置和finally恢复通过既有真实API完成，报告不将其描述成页面点击。

共15组浏览器场景通过，另对明确sourceAddressId的正式地址快照加强复验通过。结果分批执行并保存，不声称一个命令单次全跑。

|浏览器场景|结果|
|---|---|
|不完整草稿可保存且不能直接提交|通过|
|正常带图报修、推荐派单、材料、验收评价|通过|
|审核驳回|通过|
|窗口外预约拒绝后再确认、连续两次返工|通过|
|推荐外合法人工派单、异常恢复、改派及旧人员立即失去访问|通过|
|草稿历史图片、总量上限、失败重试复用上传且不误删绑定图片|通过|
|普通管理员隔离、多角色分配及旧Token撤销|通过|
|地址编辑使用空间级联且历史快照不随地址变化|通过|
|真实并发审核冲突409及未重复推进|通过|
|入住撤销即时改变二维码与跨宿舍访问范围|通过|
|503注入不清空会话，真实无效Token401退出|通过|
|上传后保存失败可取消未绑定图片|通过|
|维修记录按真实recordId展示材料、真实多轮节点历史|通过|
|超管真实停用再启用合成账号，原会话401且原密码仍可登录|通过|
|草稿与管理设施真实服务端第二页及请求有界|通过|

后端针对性回归102项通过：认证/授权、核心工作流、分类设施、地址入住/资料、私有图片以及RBAC真实HTTP。未重跑历史216项全量套件，不以旧记录代替本轮结果。

500保存失败及503服务不可用是浏览器网络层**故障注入**，仅用于验证失败交互；401/403/404/409和并发冲突为真实后端响应。后端真实事务失败回滚由CoreHttpTest验证。初期选择控件/单选框定位器错误已修正，未因此改动原UI样式；重复测试留下的真实预约冲突通过正常页面结束测试工单后复验，未清库或删除业务记录。

## 安全与数据

正式库用户/工单/记录与结构摘要和保护基线一致。独立开发库当前为7个合成用户、4角色、20权限，业务操作均留真实记录。多角色、入住和排班临时变更已恢复，演示账号密码未重置；账号停用测试结束已恢复启用。

保留一张真实已确认预约待开始的演示工单及一张真实待人工派单工单，分别见本地demonstration-pending-order.json与demonstration-assign-order.json；其余测试记录保留可追溯。统计显示实际数据，不制造趋势或伪造已完成状态。

凭据、JWT、私有图片及本地.env.local未进入源码；扫描实际7个联调密码及Token模式未发现泄漏。所有截图来自实际页面，密码输入被遮挡，无完整二维码定位码写入报告或Git。证据目录被忽略。

## 修改文件

以下是相对队友c54f487的功能差异，不把引入其V2代码误记为本轮重写UI：

- `frontend/src/AddressBook.vue`
- `frontend/src/App.vue`
- `frontend/src/FacilityView.vue`
- `frontend/src/ManagementView.vue`
- `frontend/src/OrderHistory.vue`
- `frontend/src/RecommendationChart.vue`
- `frontend/src/V2DraftForm.vue`
- `frontend/src/V2Workflow.vue`
- `frontend/src/V2Workspace.vue`
- `frontend/src/WorkerView.vue`
- `frontend/src/main.js`
- `frontend/src/session.js`
- `frontend/src/v2.js`
- 新增frontend/src/SpacePicker.vue（无自定义样式，复用Element Plus）。
- 新增frontend/tests/v2/，可重放的浏览器验证及独立测试依赖；保留原V1浏览器测试。
- 新增本报告、FULLSTACK-COVERAGE-MATRIX.md，并更新本分支FRONTEND-HANDOFF.md。

## 真实截图

- [修改前学生](frontend/artifacts/v2-final/before/student.png)、[修改前维修](frontend/artifacts/v2-final/before/repairer.png)、[修改前管理](frontend/artifacts/v2-final/before/admin.png)、[修改前权限](frontend/artifacts/v2-final/before/superadmin.png)
- [学生门户](frontend/artifacts/v2-final/after/student-portal.png)、[维修工作台](frontend/artifacts/v2-final/after/repair-workbench.png)、[管理统计](frontend/artifacts/v2-final/after/management-dashboard.png)
- [工作流控制中心](frontend/artifacts/v2-final/after/workflow-centre.png)、[流程节点多轮记录](frontend/artifacts/v2-final/after/workflow-detail.png)、[派单决策](frontend/artifacts/v2-final/after/dispatch-centre.png)
- [权限矩阵](frontend/artifacts/v2-final/after/permission-matrix.png)、[安全审计](frontend/artifacts/v2-final/after/security-audit.png)、[预约日历](frontend/artifacts/v2-final/after/appointment-calendar.png)
- [设施档案](frontend/artifacts/v2-final/after/facility-profile.png)、[人员资源](frontend/artifacts/v2-final/after/worker-resources.png)、[历史版本图片](frontend/artifacts/v2-final/draft-history-images.png)、[维修材料记录](frontend/artifacts/v2-final/repair-material-history.png)

## 尚未覆盖及交付限制

- 摄像头扫码、R2取消模块未开展。扫码能力为真实二维码生成与粘贴解析，不能描述为摄像头功能。
- 流程活动200条截断、预约历史100条提示分支未用超大数据实际触发；日历明确分页范围，不承诺全局完整资源视图。
- 小型管理字典选项仍保留完整加载；未做生产规模性能压测。bundle约1.4MB，有Vite大块提示，本轮不借此重构布局或依赖体系。
- 前端密码重置未对演示账号实际执行；对应真实HTTP安全回归通过。未将此描述为浏览器密码重置验收。
- 390px页面保留原响应式样式并提供截图，没有按新的视觉方案改写。

本轮业务闭环与关键安全联调已通过，样式保持原版，具备人工最终审核条件；不等于已发布稳定版。停止于本地待验收状态，不自动合并或推送。


## 最终依赖安全复核

安装审计发现开发依赖cross-spawn的Windows命令注入告警（GHSA-ghv9-86vm-4v8m）。仅将锁文件中的该间接依赖由7.0.6更新为7.1.2，未升级Vue、Element Plus或更改样式。更新后npm audit报告0项漏洞；再次执行lint、build和两项真实浏览器图片/维修历史复核通过。原15组浏览器及102项后端回归结论保持，额外复核不重复计数。构建仍有大块体积提示。
