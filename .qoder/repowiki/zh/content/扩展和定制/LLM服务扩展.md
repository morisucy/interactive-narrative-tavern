# LLM服务扩展

<cite>
**本文引用的文件列表**
- [llmService.ts](file://src/services/llmService.ts)
- [index.ts](file://src/types/index.ts)
- [useGameStore.ts](file://src/store/useGameStore.ts)
- [vite.config.ts](file://vite.config.ts)
- [README.md](file://README.md)
- [worldConfigs.ts](file://src/worldConfigs.ts)
- [GameplayView.tsx](file://src/components/GameplayView.tsx)
- [SetupView.tsx](file://src/components/SetupView.tsx)
- [scratch.cjs](file://scratch.cjs)
- [scratch.js](file://scratch.js)
- [scratch.html](file://scratch.html)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖分析](#依赖分析)
7. [性能考虑](#性能考虑)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本指南面向希望为交互式叙事酒馆添加新LLM提供商的开发者，围绕 llmService.ts 的接口抽象、请求参数标准化、响应格式处理、API密钥与认证、代理与CORS、错误处理与重试、跨提供商响应差异处理、性能优化以及测试与集成验证流程，提供系统化的扩展指导。文档同时解释现有 Ollama、DeepSeek、Minimax 的实现差异，并给出新增提供商的步骤与最佳实践。

## 项目结构
- 服务层：src/services/llmService.ts 提供统一的LLM调用封装与响应解析。
- 类型定义：src/types/index.ts 定义模型配置、消息、属性、天赋、响应载荷等类型。
- 存储层：src/store/useGameStore.ts 维护游戏状态与默认模型配置。
- 前端界面：src/components 下的 GameplayView.tsx 与 SetupView.tsx 提供模型配置UI。
- 开发代理：vite.config.ts 提供本地代理，将 /api 转发至本地Ollama。
- 世界配置：src/worldConfigs.ts 定义各世界类型、属性、天赋与术语。

```mermaid
graph TB
subgraph "前端"
UI1["GameplayView.tsx"]
UI2["SetupView.tsx"]
Store["useGameStore.ts"]
end
subgraph "服务层"
LLM["llmService.ts"]
Types["types/index.ts"]
Worlds["worldConfigs.ts"]
end
subgraph "开发环境"
Vite["vite.config.ts"]
end
UI1 --> Store
UI2 --> Store
Store --> LLM
LLM --> Types
LLM --> Worlds
Vite --> LLM
```

**图表来源**
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)
- [index.ts:1-95](file://src/types/index.ts#L1-L95)
- [useGameStore.ts:1-305](file://src/store/useGameStore.ts#L1-L305)
- [vite.config.ts:1-17](file://vite.config.ts#L1-L17)
- [worldConfigs.ts:1-572](file://src/worldConfigs.ts#L1-L572)

**章节来源**
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)
- [index.ts:1-95](file://src/types/index.ts#L1-L95)
- [useGameStore.ts:1-305](file://src/store/useGameStore.ts#L1-L305)
- [vite.config.ts:1-17](file://vite.config.ts#L1-L17)
- [worldConfigs.ts:1-572](file://src/worldConfigs.ts#L1-L572)

## 核心组件
- 模型配置 ModelConfig：统一承载 provider、modelName、apiKey、baseUrl、thinkEnabled、thinkLevel、narrativeLength 等字段，用于标准化不同提供商的请求参数与行为。
- 请求封装函数：
  - getRequestTimeout：按提供商与请求阶段（开场、回合、结尾、自定义、天赋）设置超时。
  - fetchWithTimeout：带AbortController的超时控制封装。
- 主要调用接口：
  - generateOpening：生成开场白与初始选项。
  - sendToLLM：常规回合推进。
  - generateEnding：生成结局标题与评论。
  - generateMoreTalents：生成天赋池。
  - parseCustomWorld：解析用户输入生成自定义世界。
- 响应解析：
  - getResponseContent：从不同提供商的响应结构中提取内容。
  - parseLLMResponse：解析并校验标准响应格式，兼容字符串选项与对象选项。
- 默认配置：useGameStore.ts 中 DEFAULT_MODEL_CONFIGS 提供三提供商的默认值。

**章节来源**
- [llmService.ts:11-44](file://src/services/llmService.ts#L11-L44)
- [llmService.ts:46-123](file://src/services/llmService.ts#L46-L123)
- [llmService.ts:235-283](file://src/services/llmService.ts#L235-L283)
- [llmService.ts:285-349](file://src/services/llmService.ts#L285-L349)
- [llmService.ts:351-405](file://src/services/llmService.ts#L351-L405)
- [llmService.ts:407-475](file://src/services/llmService.ts#L407-L475)
- [llmService.ts:195-233](file://src/services/llmService.ts#L195-L233)
- [useGameStore.ts:22-50](file://src/store/useGameStore.ts#L22-L50)

## 架构总览
LLM服务通过统一的 ModelConfig 抽象屏蔽不同提供商差异，前端通过 UI 设置 provider、apiKey、baseUrl、modelName 等，服务层根据 provider 选择不同的请求路径与参数键名，并在响应阶段统一解析为标准 LLMResponsePayload。

```mermaid
sequenceDiagram
participant UI as "前端UI"
participant Store as "游戏状态(useGameStore)"
participant LLM as "LLM服务(llmService)"
participant Provider as "LLM提供商"
UI->>Store : 更新ModelConfig(provider, apiKey, baseUrl, modelName)
Store->>LLM : 调用sendToLLM()/generateOpening()/generateEnding()
LLM->>LLM : 构建请求体(标准化参数)
alt provider=ollama
LLM->>Provider : POST /api/chat (base_url=/api)
else 其他提供商
LLM->>Provider : POST {baseUrl}/chat/completions (Authorization : Bearer apiKey)
end
Provider-->>LLM : JSON响应(内容可能含choices/message)
LLM->>LLM : 解析(getResponseContent + parseLLMResponse)
LLM-->>Store : 返回LLMResponsePayload
Store-->>UI : 更新游戏状态/渲染
```

**图表来源**
- [llmService.ts:83-107](file://src/services/llmService.ts#L83-L107)
- [llmService.ts:249-267](file://src/services/llmService.ts#L249-L267)
- [llmService.ts:265-267](file://src/services/llmService.ts#L265-L267)
- [llmService.ts:270-282](file://src/services/llmService.ts#L270-L282)
- [llmService.ts:277-279](file://src/services/llmService.ts#L277-L279)
- [llmService.ts:276-282](file://src/services/llmService.ts#L276-L282)
- [llmService.ts:270-282](file://src/services/llmService.ts#L270-L282)
- [llmService.ts:277-279](file://src/services/llmService.ts#L277-L279)
- [llmService.ts:276-282](file://src/services/llmService.ts#L276-L282)

## 详细组件分析

### 接口抽象与请求参数标准化
- 统一请求体字段：
  - model：模型名
  - messages：消息数组
  - stream：是否流式（当前统一为false）
  - temperature：温度（Minimax使用1.0，其他使用1.1或1.2）
  - max_tokens：最大生成长度（非Ollama）
  - options：Ollama专用参数（如num_predict）
  - response_format：DeepSeek JSON输出提示（当需要JSON时）
- 统一请求头：
  - Content-Type: application/json
  - Authorization: Bearer {apiKey}（当提供apiKey时）
- 统一URL：
  - Ollama：/api/chat（可通过base_url覆盖）
  - 其他提供商：{baseUrl}/chat/completions

```mermaid
flowchart TD
Start(["进入请求构建"]) --> CheckProvider{"provider=ollama?"}
CheckProvider --> |是| BuildOllama["设置base_url=/api<br/>设置options(temperature,num_predict)"]
CheckProvider --> |否| BuildOthers["设置max_tokens<br/>必要时设置response_format=json_object"]
BuildOllama --> SetHeaders["设置headers(Content-Type, Authorization?)"]
BuildOthers --> SetHeaders
SetHeaders --> SetURL["Ollama:/api/chat<br/>其他:{baseUrl}/chat/completions"]
SetURL --> Send["POST请求"]
Send --> End(["完成"])
```

**图表来源**
- [llmService.ts:83-107](file://src/services/llmService.ts#L83-L107)
- [llmService.ts:249-267](file://src/services/llmService.ts#L249-L267)
- [llmService.ts:265-267](file://src/services/llmService.ts#L265-L267)

**章节来源**
- [llmService.ts:83-107](file://src/services/llmService.ts#L83-L107)
- [llmService.ts:249-267](file://src/services/llmService.ts#L249-L267)
- [llmService.ts:265-267](file://src/services/llmService.ts#L265-L267)

### 响应格式处理与解析
- 内容提取：getResponseContent 支持 message.content 或 choices[0].message.content。
- JSON解析：parseLLMResponse
  - 去除<thinking>与<think>片段
  - 截取首个{}包裹的JSON
  - 校验必需字段：story_text、random_event、score_changes、next_options
  - 兼容字符串选项与对象选项，限制最多3个选项

```mermaid
flowchart TD
Enter(["收到响应"]) --> Extract["getResponseContent提取内容"]
Extract --> Clean["去除<thinking>/<think>片段"]
Clean --> Locate["定位首尾'{'与'}'"]
Locate --> Parse["JSON.parse截取片段"]
Parse --> Validate{"字段校验通过?"}
Validate --> |否| Fallback["返回null"]
Validate --> |是| Normalize["兼容字符串/对象选项<br/>限制3个选项"]
Normalize --> Done(["返回LLMResponsePayload"])
```

**图表来源**
- [llmService.ts:26-28](file://src/services/llmService.ts#L26-L28)
- [llmService.ts:195-233](file://src/services/llmService.ts#L195-L233)

**章节来源**
- [llmService.ts:26-28](file://src/services/llmService.ts#L26-L28)
- [llmService.ts:195-233](file://src/services/llmService.ts#L195-L233)

### 现有提供商实现差异
- Ollama
  - 本地代理：/api -> http://localhost:11434
  - 请求体：options(temperature, num_predict)
  - URL：/api/chat
- DeepSeek
  - 需要API Key
  - 请求体：max_tokens；当需要JSON时设置response_format=json_object
  - URL：{baseUrl}/chat/completions
- Minimax
  - 需要API Key
  - 温度统一为1.0
  - URL：{baseUrl}/chat/completions

**章节来源**
- [vite.config.ts:9-14](file://vite.config.ts#L9-L14)
- [llmService.ts:90-107](file://src/services/llmService.ts#L90-L107)
- [llmService.ts:256-267](file://src/services/llmService.ts#L256-L267)
- [llmService.ts:253](file://src/services/llmService.ts#L253)
- [useGameStore.ts:41-49](file://src/store/useGameStore.ts#L41-L49)

### API密钥管理与认证
- 密钥注入：当 modelConfig.apiKey 存在时，统一在请求头添加 Authorization: Bearer {apiKey}。
- UI可见性：非Ollama提供商在设置面板显示API Key与Base URL输入框。
- 默认密钥：Minimax默认内置密钥（仅供演示，不建议长期使用）。

**章节来源**
- [llmService.ts:106](file://src/services/llmService.ts#L106)
- [llmService.ts:267](file://src/services/llmService.ts#L267)
- [SetupView.tsx:769-792](file://src/components/SetupView.tsx#L769-L792)
- [SetupView.tsx:592-615](file://src/components/SetupView.tsx#L592-L615)
- [useGameStore.ts:45](file://src/store/useGameStore.ts#L45)

### 代理配置与CORS处理
- Vite开发代理：将 /api 前缀转发到本地Ollama服务地址，避免浏览器CORS限制。
- CORS策略：代理服务器通过 changeOrigin 实现跨域访问，前端无需关心CORS头。
- 请求转发：Ollama请求走 /api，其他提供商走 {baseUrl}/chat/completions。

**章节来源**
- [vite.config.ts:7-15](file://vite.config.ts#L7-L15)
- [llmService.ts:99-107](file://src/services/llmService.ts#L99-L107)
- [llmService.ts:265](file://src/services/llmService.ts#L265)

### 错误处理与重试机制
- 超时控制：fetchWithTimeout 使用 AbortController 控制请求超时，默认10分钟，按阶段与提供商定制。
- 错误返回：请求失败或响应非OK时返回null，上层可据此降级或提示。
- 重试策略：当前未实现自动重试，可在上层业务中基于返回值进行指数退避重试。

```mermaid
flowchart TD
Call(["发起请求"]) --> Timeout["等待响应<=超时?"]
Timeout --> |否| Abort["AbortController触发"]
Abort --> Catch["捕获异常并返回null"]
Timeout --> |是| OK{"response.ok?"}
OK --> |否| Null["返回null"]
OK --> |是| Parse["解析响应"]
Parse --> Done(["完成"])
```

**图表来源**
- [llmService.ts:30-44](file://src/services/llmService.ts#L30-L44)
- [llmService.ts:116-122](file://src/services/llmService.ts#L116-L122)
- [llmService.ts:276-282](file://src/services/llmService.ts#L276-L282)

**章节来源**
- [llmService.ts:30-44](file://src/services/llmService.ts#L30-L44)
- [llmService.ts:116-122](file://src/services/llmService.ts#L116-L122)
- [llmService.ts:276-282](file://src/services/llmService.ts#L276-L282)

### 不同提供商响应差异处理
- 结构差异：部分提供商返回 choices[0].message.content，部分返回 message.content。
- 流式响应：当前统一使用 stream=false，若需流式，需在上游增加ReadableStream解析与事件分发。
- 批量请求：当前未实现批量请求，若需要可扩展为数组messages并逐条处理。

**章节来源**
- [llmService.ts:26-28](file://src/services/llmService.ts#L26-L28)
- [llmService.ts:82-97](file://src/services/llmService.ts#L82-L97)
- [llmService.ts:252-262](file://src/services/llmService.ts#L252-L262)

### 性能优化建议
- 请求缓存：对相同prompt与参数组合的结果进行内存缓存，避免重复请求。
- 并发控制：限制同时向LLM发送的请求数量，防止带宽与令牌争用。
- 超时与重试：结合超时与指数退避重试，提高稳定性。
- 参数优化：根据提供商特性调整 temperature、max_tokens、top_p 等参数。
- 代理优化：确保代理服务器稳定，避免中间层阻塞。

[本节为通用建议，不直接分析具体文件]

### 新LLM提供商扩展步骤
- 步骤1：更新类型定义
  - 在 ModelProvider 中添加新提供商枚举值。
  - 在 DEFAULT_MODEL_CONFIGS 中添加默认配置。
- 步骤2：修改请求构建
  - 在请求体构建处增加新提供商分支，设置对应参数键名与默认值。
  - 在URL选择处增加新分支，设置正确的API端点。
- 步骤3：处理响应差异
  - 在 getResponseContent 中补充新提供商的响应字段映射。
  - 在 parseLLMResponse 中确保字段校验与兼容处理。
- 步骤4：UI与密钥
  - 在 SetupView.tsx/GameplayView.tsx 中为新提供商显示必要的输入项（如API Key、Base URL）。
- 步骤5：代理与CORS
  - 若需要本地代理，更新 vite.config.ts 的代理规则。
- 步骤6：测试与验证
  - 编写单元测试与集成测试，覆盖请求构建、响应解析、错误处理等场景。
  - 使用 scratch.* 文件进行快速验证。

**章节来源**
- [index.ts:3](file://src/types/index.ts#L3)
- [useGameStore.ts:22-50](file://src/store/useGameStore.ts#L22-L50)
- [llmService.ts:83-107](file://src/services/llmService.ts#L83-L107)
- [llmService.ts:249-267](file://src/services/llmService.ts#L249-L267)
- [llmService.ts:265-267](file://src/services/llmService.ts#L265-L267)
- [llmService.ts:26-28](file://src/services/llmService.ts#L26-L28)
- [llmService.ts:195-233](file://src/services/llmService.ts#L195-L233)
- [SetupView.tsx:741-792](file://src/components/SetupView.tsx#L741-L792)
- [vite.config.ts:9-14](file://vite.config.ts#L9-L14)

## 依赖分析
- 类型依赖：llmService.ts 依赖 types/index.ts 中的 ModelConfig、LLMResponsePayload、ChatMessage 等类型。
- 存储依赖：useGameStore.ts 提供默认配置与全局状态，llmService.ts 通过传入的 modelConfig 进行调用。
- 世界配置：worldConfigs.ts 提供世界与天赋定义，用于构建系统提示与上下文。

```mermaid
graph LR
Types["types/index.ts"] --> LLM["llmService.ts"]
Store["useGameStore.ts"] --> LLM
Worlds["worldConfigs.ts"] --> LLM
LLM --> UI["GameplayView.tsx / SetupView.tsx"]
```

**图表来源**
- [index.ts:1-95](file://src/types/index.ts#L1-L95)
- [useGameStore.ts:1-305](file://src/store/useGameStore.ts#L1-L305)
- [worldConfigs.ts:1-572](file://src/worldConfigs.ts#L1-L572)
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)

**章节来源**
- [index.ts:1-95](file://src/types/index.ts#L1-L95)
- [useGameStore.ts:1-305](file://src/store/useGameStore.ts#L1-L305)
- [worldConfigs.ts:1-572](file://src/worldConfigs.ts#L1-L572)
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)

## 性能考虑
- 超时与重试：结合 getRequestTimeout 与 fetchWithTimeout，合理设置阶段超时，必要时在上层实现重试。
- 缓存策略：对相同输入的响应进行缓存，减少重复请求。
- 并发限制：通过信号量或队列限制并发请求数，避免带宽与令牌争用。
- 参数调优：根据提供商特性调整 temperature、max_tokens 等参数，平衡质量与速度。
- 代理优化：确保开发代理稳定，避免中间层阻塞。

[本节为通用建议，不直接分析具体文件]

## 故障排查指南
- 代理问题
  - 症状：Ollama请求失败或CORS报错
  - 排查：确认 vite.config.ts 代理是否正确指向本地Ollama端口
- 认证问题
  - 症状：401/403
  - 排查：检查 SetupView.tsx 中API Key是否填写，llmService.ts 是否正确附加Authorization头
- 响应解析失败
  - 症状：parseLLMResponse返回null
  - 排查：确认提供商返回的JSON结构是否符合预期，必要时在 getResponseContent 中补充字段映射
- 超时问题
  - 症状：请求长时间无响应
  - 排查：检查 getRequestTimeout 的阶段与提供商配置，适当增大超时或优化模型参数

**章节来源**
- [vite.config.ts:9-14](file://vite.config.ts#L9-L14)
- [llmService.ts:106](file://src/services/llmService.ts#L106)
- [llmService.ts:195-233](file://src/services/llmService.ts#L195-L233)
- [llmService.ts:11-20](file://src/services/llmService.ts#L11-L20)

## 结论
通过统一的 ModelConfig 抽象与标准化的请求/响应处理，项目实现了对Ollama、DeepSeek、Minimax的无缝集成。新增提供商只需在请求构建、响应解析与UI配置上做最小改动，并配合代理与密钥管理即可快速上线。建议在生产环境中完善缓存、并发控制与重试机制，以提升稳定性与用户体验。

## 附录

### A. 新增提供商的测试与集成验证流程
- 单元测试
  - 覆盖请求体构建：不同提供商的参数键名与默认值
  - 覆盖响应解析：不同提供商的响应字段映射
  - 覆盖错误处理：超时、非OK响应、JSON解析失败
- 集成测试
  - 使用 scratch.html 发送真实请求，验证端点与鉴权
  - 使用 scratch.cjs 修改默认模型名与密钥，验证运行时切换
  - 使用 scratch.js 修改温度参数，验证不同提供商的温度差异
- UI验证
  - 在 SetupView.tsx/GameplayView.tsx 中验证API Key与Base URL输入框显示
  - 验证切换提供商后默认配置正确加载

**章节来源**
- [scratch.html:1-20](file://scratch.html#L1-L20)
- [scratch.cjs:1-10](file://scratch.cjs#L1-L10)
- [scratch.js:1-4](file://scratch.js#L1-L4)
- [SetupView.tsx:741-792](file://src/components/SetupView.tsx#L741-L792)