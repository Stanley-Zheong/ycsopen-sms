# 上游返回携号转网解析设计

关联 Issue：[#133](https://github.com/Stanley-Zheong/ycsopen-sms/issues/133)

## 目标

在不改变短信发送、回执和计费状态机的前提下，接收每次上游返回并建立独立的携号转网解析任务。任务解析明确的结构化字段和文本标记，保存可审计的处理结果；有效命中时刷新现有 `mobile_portability` 查询缓存。

## 方案选择

1. 在 `HttpMessageDeliveryService` 中同步解析：改动少，但解析异常会和发送事务耦合，不能满足独立重试和故障隔离。
2. 仅扩展 `delivery_reports`：可复用现有回执表，但混合两个生命周期，无法表达未命中/解析失败任务，也会污染送达事实。
3. **采用独立结果任务表 + worker（本次实现）**：上游 SPI 只传递受控响应摘要，发送链路入队后由独立 scheduler 处理；唯一响应指纹保证幂等，失败只影响携转链路。

## 当前与目标状态

当前 HTTP 上游只提取 `providerMessageId/status/error*`，`mobile_portability` 只能由号码归属服务读取或人工保存。目标链路为：

```text
provider response
  -> ProviderSubmitResult.responsePayload（最多 4000 字符）
  -> upstream_portability_results(PENDING)
  -> PortabilityParseScheduler
  -> MATCHED / NOT_MATCHED / INVALID / FAILED
  -> MATCHED 时更新 mobile_portability
```

## 不变量与安全边界

- 上游返回的发送状态先按原逻辑落到 outbox/message task；解析失败不得回滚发送、回执或计费。
- `response_digest` 唯一，重复投递只更新任务时间，不生成重复结果。
- 响应载荷入队前会将手机号模式替换为 `<mobile-redacted>`，仅保留携转识别所需的非敏感字段。
- 携转缓存写入使用独立事务；缓存失败只进入解析任务重试，不污染发送或任务状态事务。
- 解析器只有在手机号、原运营商、当前运营商均有效且运营商不同时才产生 MATCHED。
- 任务表只保存受控长度响应；手机号只保存 hash/mask，日志和查询接口不返回明文。
- 缓存联动通过现有 `NumberAttributionService`，避免另造携转写入规则。

## 本次实现边界

- 支持 HTTP JSON 的递归字段读取、运营商中英文枚举归一化和明确携转标记。
- CMPP/Sandbox 通过相同 SPI 入队；没有响应载荷时记录已处理未命中。
- 提供管理台后端查询接口 `/api/v1/console/number-attribution/upstream-portability`，权限为 `number-attribution:upstream-portability`。
- 不新增管理台页面，不猜测未知供应商格式；后续可基于脱敏供应商 fixture 扩展解析规则。
