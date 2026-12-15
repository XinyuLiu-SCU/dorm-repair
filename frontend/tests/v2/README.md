# V2真实浏览器验证

仅用于明确的V2隔离开发库及127.0.0.1:5192前端；真实Edge浏览器、真实登录和业务写入。不是Mock成功响应测试。保留全部V1测试，不改变前端生产依赖。

先启动隔离18081/5192，准备既有7个合成账号（synthetic_final_superadmin、synthetic_final_admin、synthetic_final_student1/2、synthetic_final_repairer1/2/3），有效入住、合成设施项目及未来至少7天的技能/可用时间。凭据JSON为账号名到随机密码的映射，仅用本机受限文件，不入Git。测试结束保留真实业务记录，失败后不能清库或盲目重跑，应通过既有界面处理未完成合成工单。

在本目录：`npm.cmd ci`。设置当前进程环境变量V2_DEMO_CREDENTIALS_FILE为私密JSON绝对路径，按需V2_E2E_OUTPUT为本机证据目录。依次运行npm run test:core、test:extended、test:safety、test:records-images。浏览器使用已安装Microsoft Edge，不需要修改系统浏览器配置。

core覆盖正常/驳回/改期拒绝与再确认/两轮返工/材料/评价；extended覆盖推荐外合法人工派单、异常恢复改派、历史图片/失败重试及多角色旧Token撤销；safety覆盖空间级联、并发409、入住撤销与跨宿舍、401及503故障注入；records-images覆盖未绑定图片取消和真实recordId材料/多轮节点历史。

503与图片保存500通过浏览器网络故障注入，只证明错误交互；其他业务成功响应全部来自真实后端。权限及排班变更使用既有API且finally恢复；不新增权限、表或后端接口。截图可能包含合成业务资料，只存于忽略的artifacts目录，不写入密码/Token，不提交二维码完整定位码。

补充：npm run test:accounts验证合成账号停用/启用与原会话失效；npm run test:pagination验证草稿和设施第二页及列表不预加载详情，前提为隔离夹具中已有超过20条合成草稿。所有脚本均为有状态验证，不自动清库，禁止在正式环境运行。
