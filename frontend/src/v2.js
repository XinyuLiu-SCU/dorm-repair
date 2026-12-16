import { http, live } from "./orders";

export const v2 = live && import.meta.env.VITE_API_VERSION !== "1";
export const authPath = v2 ? "/v2/auth" : "/auth";
export const get = async (path, config) =>
  (await http.get("/v2" + path, config)).data;
export const post = async (path, data) =>
  (await http.post("/v2" + path, data)).data;
export const orderPath = (id) => "/orders/" + encodeURIComponent(id);

export async function allItems(path) {
  const items = [];
  for (let page = 0; ; page++) {
    const result = await get(path, { params: { page, size: 100 } });
    items.push(...result.items);
    if (!result.items.length || items.length >= result.total) return items;
  }
}

export function explain(error) {
  const data = error.response?.data;
  const status = error.response?.status;
  const message =
    {
      400: "输入格式或业务参数不正确，请检查后重试。",
      403: "当前账号无权执行此操作。",
      404: "记录不存在或当前账号无法查看。",
      409: "当前记录或资源状态已变化，请刷新后检查。",
      503: "后端服务未就绪，请稍后重试。",
    }[status] ||
    data?.message ||
    error.message;
  return data?.requestId
    ? message + "（请求编号 " + data.requestId + "）"
    : message;
}

export const stageNames = {
  REVIEW: "待审核",
  ASSIGN: "待派单",
  APPOINTMENT: "时段待协调",
  START: "待开始维修",
  WORK: "维修中",
  EXCEPTION: "异常待协调",
  ACCEPT: "待验收",
  COMPLETED: "已完成",
  REJECTED: "已驳回",
};

export const actions = {
  REVIEW: [
    { label: "审核通过", path: "review", values: { approved: true } },
    { label: "驳回", path: "review", values: { approved: false } },
  ],
  ASSIGN: [{ label: "派单", path: "assign", field: "repairerId" }],
  PROPOSE_APPOINTMENT: [
    { label: "安排时段 / 申请改期", path: "appointment", field: "appointment" },
  ],
  DECIDE_APPOINTMENT: [
    {
      label: "同意改期",
      path: "appointment/decision",
      values: { accepted: true },
    },
    {
      label: "这个时段不方便",
      path: "appointment/decision",
      values: { accepted: false },
      field: "reason",
    },
  ],
  DECLINE_NOTIFIED_APPOINTMENT: [{
    label: "这个时间不方便",
    path: "appointment/decision",
    values: { accepted: false },
  }],
  REMIND_APPOINTMENT: [{ label: "提醒学生确认", path: "appointment/remind" }],
  START_REPAIR: [{ label: "开始维修", path: "start" }],
  SUBMIT_RESULT: [
    { label: "提交维修结果", path: "result", field: "description" },
  ],
  REPORT_EXCEPTION: [
    { label: "报告异常", path: "exception", field: "exception" },
  ],
  HANDLE_EXCEPTION: [
    {
      label: "恢复维修",
      path: "exception/handle",
      values: { decision: "RESUME" },
      field: "reason",
    },
    {
      label: "重新派单",
      path: "exception/handle",
      values: { decision: "REASSIGN" },
      field: "reason",
    },
  ],
  ACCEPT: [
    { label: "验收通过", path: "acceptance", values: { accepted: true } },
    {
      label: "申请返工",
      path: "acceptance",
      values: { accepted: false },
      field: "reason",
    },
  ],
  EVALUATE: [{ label: "评价维修", path: "evaluation", field: "stars" }],
};
