# V2.0 Final 前后端覆盖矩阵（联调后）

2026-12-02。后端8b278ca；前端c54f487加本地功能补丁；integration/v2-final-review。用户最终约束为保留队友原版UI，取消本轮整体视觉重构。样式校验以c54f487为准，不以更早V1.1为准。

|功能|真实API（/api/v2）|当前前端与权限|验证与边界|
|---|---|---|---|
|真实工作流|orders/{id}/workflow、bpmn、events|V2Workflow、工作流功能入口；授权参与者|真实XML/任务/历史高亮、节点点击显示3次维修活动已验证；不编辑模型、不直接完成任务|
|推荐及人工派单|recommendations、assign|RecommendationChart、V2Workspace；legacy:admin|真实前三名/权重/分项/排除原因；推荐外合法人员人工指定通过；推荐不是预约|
|动态RBAC|auth/me、roles、permissions、users/{id}/roles|ManagementView权限矩阵，session/main按permissions导航|多角色分配、撤回、旧Token401通过；不按固定角色名称授权|
|账号与审计|users、enable/disable/reset-password、audit-events|超管复用管理端|浏览器停用/启用与会话失效通过；密码修改/重置等由RbacHttpTest真实HTTP回归覆盖，本轮未对联调账号重置密码|
|预约协商|appointment、appointment/decision|学生决定、维修人员提议|窗口外拒绝、再提议并确认通过；资源冲突真实409，不静默改期|
|技能容量可用时间|workers、workers/me、workers/me/availability|WorkerView；管理员配置、维修本人维护时间|后端回归及真实页面/日历加载通过；日历明确按工单分页，不声称全校完整视图|
|空间层级|catalog/select/*、catalog/admin/*|SpacePicker、FacilityView、ManagementView|地址编辑级联与真实PATCH通过；设施空间按展开读取；管理字典保留既有权限规则|
|设施及二维码|facilities、resolve、qr.png|FacilityView、管理档案|管理范围与普通可选范围区分；浏览器粘贴解析及跨宿舍404通过；二维码生成解码由CatalogHttpTest覆盖，不宣称摄像头扫码|
|分类与维修项目|catalog/tree、select/items|V2DraftForm常用项目、分类选择|真实快捷项目选择及按地址成单通过；沿用8根分类/三级及有效路径约束|
|入住与数据范围|residencies、residencies/me|独立管理入口与本人读取|授权撤销后同一旧会话扫码立即404，恢复后有效；地址不产生入住授权|
|地址与默认|addresses、default、disable|AddressBook服务端分页、SpacePicker|浏览器级联修改、源地址关联的正式快照保持通过；默认唯一及并发由PreparationHttpTest覆盖|
|草稿与历史|drafts、revisions、abandon|V2DraftForm|不完整保存与正式提交分离；真实历史修订和对应版本图片通过；草稿第二页通过|
|私有图片|images、cancel、revision/images、order/images|V2DraftForm/OrderHistory授权Blob|旧+新合计6张，保存失败复用上传，未绑定取消，绑定图片409保护通过；重编码/格式等由PrivateImageHttpTest覆盖|
|正式成单|drafts/{id}/submit|本人当前明确完整修订|带图、设施及本人地址两种来源真实成单；后端复核资格；并发及事务回滚由CoreHttpTest覆盖|
|维修与材料|start、result、records、events|V2Workspace材料输入、OrderHistory关联|实际materials提交，正数量含三位小数约束；recordId/round关联显示通过，不是库存系统|
|异常与改派|exception、exception/handle|维修人员反馈，管理员协调|无法入室恢复、缺材料改派、旧预约取消和原维修人员立即404通过|
|验收返工|acceptance|本人学生allowedActions|连续两次返工、第三轮通过，3条真实记录/3次节点活动通过|
|评价与统计|evaluation、statistics、workflow/tasks|本人评价，管理员真实统计与待办|正常完整闭环至五星评价通过；图表没有模拟趋势/成本/SLA数据|
|事务并发与错误|统一version/requestId/错误契约|各表单/路由错误恢复|真实401/403/404/409、并发审核一次推进；503及图片保存500为明确故障注入，不能当作真实服务故障复现|

## 没有扩大的范围

未增加后端接口、表、权限或业务模块。R2并行资源流程、库存采购、投诉、巡检、公共讨论区/公共工单合并仍未实现且不属于Final强制交付。图示使用当前实际dormRepairV2，不把R2候选图冒充运行模型。

## 保留限制

管理角色/权限及小型字典下拉仍沿用完整选项加载；高增长的工单、草稿、地址、预约和设施树已按分页/按需读取。无新增后端聚合接口，资源日历仅显示当前工单分页及当前人员页的真实预约。流程历史按后端前200条上限，材料事件每次100条按需继续读取；阈值分支文案按源码修正，本轮未制造超过200个活动的流程。摄像头扫码和生产规模压测不在本轮已验证范围。
