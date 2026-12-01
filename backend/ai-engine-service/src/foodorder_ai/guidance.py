from contextlib import aclosing

from foodorder_ai.knowledge import RuleIndex
from foodorder_ai.provider import EngineError, Provider
from foodorder_ai.schemas import FinalAnswer, StepRequest, ToolCalls
from foodorder_ai.tasks import plan


class GuidedProvider:
    """显式测试模式：规则只作经校验的摘录，业务推理只接收收窄后的工具。"""

    def __init__(self, delegate: Provider, index: RuleIndex):
        self.delegate, self.index = delegate, index

    async def stream(self, request: StepRequest):
        if request.promptVersion == "user-proposal-v1":
            async with aclosing(self.delegate.stream(request)) as events:
                async for event in events:
                    yield event
            return
        results = [result for exchange in request.toolExchanges for result in exchange.results]
        failure = next((result for result in reversed(results) if result.status != "ok"), None)
        if failure:
            messages = {
                "not_found": "没有找到该对象，请核对编号后重新查询。",
                "forbidden": "无权查看该对象，请从本人可访问的页面重新查询。",
                "invalid_arguments": "查询参数不合法，请核对编号后重新查询。",
                "unavailable": "查询服务暂不可用，未取得可靠事实；请稍后明确对象重新查询。",
                "unknown": "查询结果尚未确认，不能据此作业务结论，请稍后核实。",
            }
            yield FinalAnswer(content=messages[failure.status])
            return
        for result in results:
            if result.name.startswith("search_") and (
                result.data == []
                or isinstance(result.data, dict)
                and result.data.get("records") == []
            ):
                yield FinalAnswer(
                    content="没有找到匹配结果，请调整名称或范围；不会替你选定其他商品或商家。"
                )
                return
        task = plan(request)
        if task.clarification:
            yield FinalAnswer(content=task.clarification)
            return
        if task.name == "rules":
            yield FinalAnswer(content=self.index.answer(request.content))
            return
        narrowed = request.model_copy(
            update={
                "allowedTools": [tool for tool in request.allowedTools if tool.name in task.tools],
            }
        )
        allowed = {tool.name for tool in narrowed.allowedTools}
        if not allowed and not request.toolExchanges:
            yield FinalAnswer(
                content="当前没有可用的授权查询工具，无法核实业务事实。请到对应页面查看。"
            )
            return
        async with aclosing(self.delegate.stream(narrowed)) as events:
            async for event in events:
                if isinstance(event, ToolCalls) and any(
                    call.name not in allowed
                    or (
                        task.subject_id is not None
                        and call.arguments.get(
                            {"orders": "orderId", "dishes": "dishId", "merchants": "merchantId"}[
                                task.name
                            ]
                        )
                        != int(task.subject_id)
                    )
                    for call in event.calls
                ):
                    raise EngineError("INVALID_OUTPUT", 502)
                yield event

    async def close(self):
        await self.delegate.close()
