保持当前视角，沿给定水平角度直行一小段；遇障碍或险境会停车。不在公开聊天中做广告，但 MCP 可直接调用。

## 必填

- **angle**（数字，可小数）：相对**收到请求时**伙伴视角的偏转角（度）。正值向右：0 朝前，+90 向右，-90 向左，180 向后。
- **distance**（数字）：直行距离（格），须 **0.1 ≤ distance ≤ 4**。

## 成功条件

仅当 **success** 为 true 且 **outcome** 为 **COMPLETED** 时表示走完请求距离。

## 合法示例

```json
{"angle": 0, "distance": 2}
```

```json
{"angle": 37.5, "distance": 1}
```

## 常见错误

- 缺少 angle 或 distance → MCP **INVALID_ARGUMENTS**。
- distance 或 angle 非有限数、或 distance 超出范围 → 执行层 **INVALID_TARGET** 或校验失败。