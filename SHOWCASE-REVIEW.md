# V2 Final 演示数据与页面调整验收材料

本轮仅在integration/v2-final-review本地工作树调整前端及演示脚本；后端基线8b278ca，未提交、合并或推送。复用18081与5192原进程；启动探测因端口占用退出，没有替换密钥。正式库与8080/18080未写入。

## 实际数据

|对象|隔离库实际数量|
|---|---|
|users|78|
|orders|147|
|evaluations|53|
|records|82|

本轮新增60名中文虚构姓名学生、10名维修人员、1名普通管理员，连同原有合成账号共78名。普通管理员共2名，全权管理员1名；保留旧3名联调维修员，因此数据库实际维修员多于10名。新增数据通过既有HTTP接口创建，未直接更新工单状态或编造历史时间。

新增维修员具有3个显式根分类对应的具体项目技能、3–5级技能、不同驻点、6或7单容量及21天可用窗口。容量配置曾触发409，随后根据在途规模显式调整合成人员配置，未绕过校验。新项目技能按专业范围补充。预约使用真实未来时间；完成单创建时间为实际生成时间，未伪造往月趋势。

一致性：缺流程实例、活动预约重叠、容量超限、技能不符、结束流程残留任务、在途流程无任务六项均为0，详见data-consistency.json。首批120单的八个根分类及十名新维修人员均有至少3单；保留原业务记录。

## 可重复初始化

先使用已有安全工具建立首个管理员和C阶段合成空间。不提供默认密码。凭据映射使用现有受限本机work/final-demo-credentials.local.json，绝不能上传Git。脚本没有清库功能，只允许本机18081及dorm_repair_v2_dev。

在仓库根运行，Python需Pillow（仅图片预处理时）：

```powershell
$env:V2_REPO = '后端仓库绝对路径（包含既有work私密凭据文件）'
python scripts/showcase/showcase-seed.py
python scripts/showcase/showcase-illustrated.py
python scripts/showcase/showcase-cases.py
python scripts/showcase/showcase-check.py
```

需要本机PostgreSQL客户端；当前脚本客户端位置D:/pgsql/bin/psql.exe、用户名sota，复用本机信任认证；异机需自行修改客户端位置/改用对应开发凭据。凭据只保存在忽略目录，随机生成新增账号密码，不重置已有密码。进度存于work/showcase-state.local.json；不要删除进度文件后盲目重建。重复执行已完成初始化的工单不再推进，因此保留人工后续操作；中途失败只恢复尚未完成的生成步骤。已实际重复运行seed，正式工单与评价数量保持不变。

## 演示账号与重点工单

学生synthetic_demo_student_01至60；维修synthetic_demo_worker_01至10；业务管理员synthetic_final_admin、synthetic_demo_admin_02；全权管理员synthetic_final_superadmin。密码见本机私密映射，不写入本材料。

|案例|工单|学生|维修人员|演示步骤|
|---|---|---|---|---|
|rework1|76|synthetic_demo_student_02|synthetic_demo_worker_02|1次返工，停在下一轮待维修|
|rework2|83|synthetic_demo_student_09|synthetic_demo_worker_09|2次返工，停在下一轮待维修|
|negotiation0|146|synthetic_demo_student_21|synthetic_demo_worker_01|拒绝后等待重新协商|
|negotiation1|147|synthetic_demo_student_22|synthetic_demo_worker_02|拒绝后重新协商并确认|
|REVIEW|134|synthetic_demo_student_60|synthetic_demo_worker_10|按详情allowedActions继续演示；状态以实时接口为准|
|ASSIGN|128|synthetic_demo_student_54|synthetic_demo_worker_04|按详情allowedActions继续演示；状态以实时接口为准|
|APPOINTMENT|129|synthetic_demo_student_55|synthetic_demo_worker_05|按详情allowedActions继续演示；状态以实时接口为准|
|START|130|synthetic_demo_student_56|synthetic_demo_worker_06|按详情allowedActions继续演示；状态以实时接口为准|
|WORK|131|synthetic_demo_student_57|synthetic_demo_worker_07|按详情allowedActions继续演示；状态以实时接口为准|
|EXCEPTION|133|synthetic_demo_student_59|synthetic_demo_worker_09|按详情allowedActions继续演示；状态以实时接口为准|
|ACCEPT|132|synthetic_demo_student_58|synthetic_demo_worker_08|按详情allowedActions继续演示；状态以实时接口为准|

学生：服务首页→我要报修→选择项目和地址→说明及图片→保存草稿并检查资料→确认提交。管理员：待审核→审核→派单决策→候选评分/排除原因→人工确认。维修：我的任务→预约→开始维修→材料与结果→学生验收或返工→评价。原有异常恢复和改派记录保留，新增异常待协调9单可现场继续处理；未声称本轮对每一异常分支都重新执行浏览器验收。

## 页面调整

- 原workspace.css保留，继续使用米色/棕色/灰绿的队友设计。没有替换成新后台主题。
- 学生新增服务页内明确入口：报修、工单、待办、草稿、地址。表单从首页独立进入，按故障位置、预约偏好、说明图片、保存与正式提交组织；资料完整性与正式成单仍分开。
- 管理业务队列前置，统计后置；导航分业务办理、流程与资源、基础资料维护、账号权限。工作流保留独立控制中心与真实bpmn-js。
- 派单与维修操作在工单内联处理区完成，历史在后；推荐评分、权重、候选和原因仍使用后端，人工选择最终校验。
- 修复截图中发现的页内导航误继承侧栏样式、重复激活、看板空列以及候选展示过长。仅对新业务布局追加showcase.css。
- 二维码、权限矩阵、设施档案、日历继续复用原真实功能。

## 校园照片与故障素材

实际查看17张原照片并生成对照图。仅使用084F10735797F5C87475CDACDEA6A784.jpg一张湖景，替换登录页原有装饰区；横向构图清晰、蓝绿协调、无明显车牌及宿舍内部细节。学生首页未强加横幅，管理端和维修端未放风景。其他照片主要因车牌、晾晒细节或竖幅裁剪不合适未采用。实际效果见screenshots/login-campus.png。

故障候选23张，实际查看后仅保留11种不同照片绑定11张新增工单。含门窗破损、墙面裂缝/起皮、空调滤网、烧蚀插座；未把酒馆、人像、野外水渠等误搜索结果作为故障照片。未凑到20–40张，不以重复裁剪冒充不同素材。说明明确标记“授权故障示例，非该宿舍实拍”；文件、作者、原始页面及CC许可证见docs/showcase/fault-images/sources.json。图片通过真实上传重新编码、私有授权读取，没有静态公开业务图片URL。

## 实际验证

- 最新真实Edge页面检查14项通过，控制台错误0；真实写入/安全浏览器验证4项通过，错误0。两组记录分别见browser-results.json、functional-results.json，不将只读截图称为全部业务端到端验收。
- lint、build通过，Vite仍有约1.4MB大块提示。
- 本轮JWT与CoreHttp定向回归：21项；详细结果：[{"name": "com.dormrepair.security.AuthenticationTest", "tests": "4", "failures": "0", "errors": "0", "skipped": "0"}, {"name": "com.dormrepair.security.AuthorizationTest", "tests": "6", "failures": "0", "errors": "0", "skipped": "0"}, {"name": "com.dormrepair.v2.identity.CoreHttpTest", "tests": "11", "failures": "0", "errors": "0", "skipped": "0"}]。不是重新跑全部历史测试。
- 重复初始化、真实HTTP成功及容量409均有日志；数据一致性脚本只读SQL，不修改业务状态。

## 截图

screenshots下含student-home、worker-home、admin-home、repair-form、dispatch-decision、dispatch-illustrated、repair-processing、repair-materials-editor、workflow-centre、appointment-calendar、permission-matrix、facility-archive、login-campus等实际运行截图。先逐页看效果，再决定是否归档。当前访问http://127.0.0.1:5192。

## 限制与仍需审核

1. 保留的旧目录及首批复用项目仍有“虚构故障项目0_0”式名称，历史快照没有被改写；新增图片项目使用明确中文故障名称。这部分数据文案仍需逐页审核，不能声称全部历史演示资料已自然化。
2. 新故障图片11种，未达到建议20–40种；没有给不匹配类别硬配图。
3. 日历沿用现有分页范围并明确提示，不新增后端全局查询；大量资源的完整调度总览仍受现有接口限制。
4. 本轮没有重新执行所有旧安全与极端并发场景；保留已有测试，不将此前结果冒充本轮结果。
5. 演示初始化依赖已有安全管理员及C合成空间，当前不是任意空机器一键部署；账号密码文件和进度须保留在本机忽略目录。
