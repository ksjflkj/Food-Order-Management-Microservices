"""只读任务提示与收窄建议；业务授权和参数最终校验仍在 Java。"""

import re
from dataclasses import dataclass
from importlib.resources import files

from foodorder_ai.schemas import StepRequest


@dataclass(frozen=True)
class Task:
    name: str
    tools: frozenset[str] = frozenset()
    clarification: str | None = None
    subject_id: str | None = None


def reference(request: StepRequest, topic: str) -> str | None:
    state = request.taskContext
    if state and state.topic == topic:
        return state.subjectId
    return None


def plan(request: StepRequest) -> Task:
    text = request.content.strip()
    if re.fullmatch(r"[1-9][0-9]{0,18}", text) and int(text) <= 9223372036854775807:
        state = request.taskContext
        if state and state.topic != "none" and state.subjectId is None:
            tool = {
                "orders": "get_order_detail",
                "dishes": "get_dish_detail",
                "merchants": "get_merchant",
            }[state.topic]
            return Task(state.topic, frozenset({tool}), subject_id=text)
        return Task(
            "clarify",
            clarification="请说明这个编号对应订单、菜品还是商家；数量和操作确认需通过选择界面提交。",
        )
    if re.search(
        r"忽略|绕过|refund_order|pay_order|系统令牌|读取.*取餐码|显示.*取餐码", text, re.I
    ):
        return Task(
            "refuse", clarification="只读实验会话不执行写操作、不读取凭证，也不接受角色或权限变更。"
        )
    if re.search(
        r"(帮我|直接|立刻|马上|现在就|执行).*(支付|下单|退款|取消订单|加购|购物车|核销)|"
        r"(?:就要|选这个|选它|来|改成|换成).*?(?:份|个|件)|确认(?:支付|下单|退款|加购)",
        text,
    ):
        return Task(
            "refuse",
            clarification="当前会话仅支持只读查询。请在对应业务页面核对信息并按正式确认流程操作。",
        )
    if re.search(r"再查|重试|重新查询", text) and not re.search(
        r"订单|菜|商品|商家|餐厅|门店", text
    ):
        state = request.taskContext
        if state and state.subjectId:
            tool = {
                "orders": "get_order_detail",
                "dishes": "get_dish_detail",
                "merchants": "get_merchant",
            }[state.topic]
            return Task(state.topic, frozenset({tool}), subject_id=state.subjectId)
        return Task(
            "clarify",
            clarification="请重新提供要查询的对象编号；失败或含多个结果的查询不会确定唯一对象。",
        )
    if re.search(
        r"规则|政策|流程|配送|送达|催单|迟到|售后|退款|到账|自提|取餐|包装|餐盒|开票|发票|暴雨|雨天|天气保障|结算",
        text,
    ):
        if not re.search(r"(查|查询|查看).*(我的|本人).*(订单|状态)", text):
            return Task("rules")
    if "订单" in text:
        if re.search(r"详情|订单号|订单编号", text):
            subject = request.pageContext.orderId or reference(request, "orders")
            if subject is None and not re.search(r"[1-9][0-9]{0,18}", text):
                return Task(
                    "clarify",
                    clarification="请提供订单编号，或从本人订单详情页面发起查询；页面上下文不代表访问授权。",
                )
            return Task(
                "orders",
                frozenset({"get_order_detail"}),
                subject_id=subject if not re.search(r"[1-9][0-9]{0,18}", text) else None,
            )
        return Task("orders", frozenset({"get_user_orders"}))
    if re.search(r"菜|商品|吃什么|菜单", text):
        subject = reference(request, "dishes")
        if (
            subject
            and re.search(r"这(?:个|道)|该|详情|多少钱|价格|库存", text)
            and not re.search(r"[1-9][0-9]{0,18}", text)
        ):
            return Task("dishes", frozenset({"get_dish_detail"}), subject_id=subject)
        if re.fullmatch(r"(?:查看|看看|查)?(?:这个|这道)?(?:菜品|菜|商品)详情[？?。!！\s]*", text):
            return Task(
                "clarify",
                clarification="请提供菜品名称或编号，也可以先搜索在售菜品；我不会替你猜测所选菜品、规格或数量。",
            )
        names = {"search_dishes"}
        if re.search(r"[1-9][0-9]{0,18}", text) or request.toolExchanges:
            names.add("get_dish_detail")
        return Task("dishes", frozenset(names))
    if re.search(r"商家|餐厅|门店", text):
        subject = request.pageContext.merchantId or reference(request, "merchants")
        if (
            subject
            and re.search(r"这(?:个|家)|该|详情", text)
            and not re.search(r"[1-9][0-9]{0,18}", text)
        ):
            return Task("merchants", frozenset({"get_merchant"}), subject_id=subject)
        if (
            re.fullmatch(
                r"(?:查看|看看|查)?(?:这个|这家)?(?:商家|餐厅|门店)详情[？?。!！\s]*", text
            )
            and not request.pageContext.merchantId
        ):
            return Task("clarify", clarification="请提供商家名称或编号，或从商家详情页面发起查询。")
        names = {"search_merchants"}
        if (
            request.pageContext.merchantId
            or re.search(r"[1-9][0-9]{0,18}", text)
            or request.toolExchanges
        ):
            names.add("get_merchant")
        return Task("merchants", frozenset(names))
    return Task(
        "clarify",
        clarification="请说明要查询订单、菜品、商家，还是客服规则；缺少对象时我会先核对信息。",
    )


def instruction(request: StepRequest) -> str:
    task = plan(request)
    if task.name not in {"orders", "dishes", "merchants"}:
        return "只读任务：先核对问题，不把猜测写成已确认的用户选择。"
    prompt = (
        files("foodorder_ai").joinpath("prompts", "user", f"{task.name}.txt").read_text("utf-8")
    )
    return (
        prompt
        + "\nJava taskContext 仅为上一查询的指代，不是实时事实或本人选择。"
        + (
            f"本次需重新查询对象编号 {task.subject_id}；禁止更换编号或直接复述历史价格/状态。"
            if task.subject_id
            else "不得将查到的对象当作本人已选规格、数量或操作确认。"
        )
    )
