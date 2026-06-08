# LLM服务集成

<cite>
**本文引用的文件列表**
- [llmService.ts](file://src/services/llmService.ts)
- [types/index.ts](file://src/types/index.ts)
- [worldConfigs.ts](file://src/worldConfigs.ts)
- [useGameStore.ts](file://src/store/useGameStore.ts)
- [App.tsx](file://src/App.tsx)
- [GameplayView.tsx](file://src/components/GameplayView.tsx)
- [EndgameView.tsx](file://src/components/EndgameView.tsx)
- [SetupView.tsx](file://src/components/SetupView.tsx)
- [CustomWorldUploadView.tsx](file://src/components/CustomWorldUploadView.tsx)
- [package.json](file://package.json)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构总览](#架构总览)
5. [详细组件分析](#详细组件分析)
6. [依赖分析](#依赖分析)
7. [性能考量](#性能考量)
8. [故障排查指南](#故障排查指南)
9. [结论](#结论)
10. [附录](#附录)

## 简介
本文件面向“交互式叙事酒馆”项目的LLM服务集成，系统性阐述llmService的设计与实现，覆盖统一接口设计、API规范、故事生成算法流程、错误处理与重试策略、API密钥与安全、调试与监控、扩展新LLM提供商的指导，以及性能优化与最佳实践。文档同时给出面向非技术读者的高层概览与面向开发者的代码级细节。

## 项目结构
本项目采用前端React + Zustand状态管理 + TypeScript的架构，LLM服务集中在src/services/llmService.ts中，类型定义位于src/types/index.ts，世界配置位于src/worldConfigs.ts，全局状态位于src/store/useGameStore.ts，UI组件位于src/components/目录下。

```mermaid
graph TB
subgraph "应用层"
UI_Setup["SetupView.tsx"]
UI_Game["GameplayView.tsx"]
UI_End["EndgameView.tsx"]
UI_Custom["CustomWorldUploadView.tsx"]
UI_App["App.tsx"]
end
subgraph "服务层"
Store["useGameStore.ts"]
Types["types/index.ts"]
WorldCfg["worldConfigs.ts"]
LLM["llmService.ts"]
end
UI_Setup --> Store
UI_Game --> Store
UI_End --> Store
UI_Custom --> Store
UI_App --> Store
Store --> LLM
Store --> WorldCfg
LLM --> Types
WorldCfg --> Types
```

图表来源
- [App.tsx:1-200](file://src/App.tsx#L1-L200)
- [useGameStore.ts:1-305](file://src/store/useGameStore.ts#L1-L305)
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)
- [types/index.ts:1-95](file://src/types/index.ts#L1-L95)
- [worldConfigs.ts:1-572](file://src/worldConfigs.ts#L1-L572)

章节来源
- [package.json:1-40](file://package.json#L1-L40)
- [App.tsx:1-200](file://src/App.tsx#L1-L200)
- [useGameStore.ts:1-305](file://src/store/useGameStore.ts#L1-L305)
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)
- [types/index.ts:1-95](file://src/types/index.ts#L1-L95)
- [worldConfigs.ts:1-572](file://src/worldConfigs.ts#L1-L572)

## 核心组件
- 统一LLM服务接口：封装不同提供商的差异，统一生成开场、回合推进、结局生成、天赋生成、自定义世界解析等能力。
- 类型系统：定义ModelConfig、LLMResponsePayload、GameSetup、DynamicAttribute、CustomWorldConfig等核心类型，确保跨模块一致的数据契约。
- 世界配置：内置多套预设世界，支持自定义世界解析与注入。
- 状态管理：Zustand集中管理游戏状态、模型配置、历史记录、会话ID等，保障并发与回放一致性。
- UI组件：提供模型配置面板、角色创建、游戏界面、结局界面、自定义世界上传等交互。

章节来源
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)
- [types/index.ts:1-95](file://src/types/index.ts#L1-L95)
- [worldConfigs.ts:1-572](file://src/worldConfigs.ts#L1-L572)
- [useGameStore.ts:1-305](file://src/store/useGameStore.ts#L1-L305)

## 架构总览
LLM服务通过统一的请求封装与超时控制，对接本地Ollama与云端DeepSeek、Minimax三类提供商。UI通过useGameStore触发LLM调用，LLM返回标准化的JSON结构，UI据此渲染故事、选项与属性变化。

```mermaid
sequenceDiagram
participant UI as "UI组件"
participant Store as "useGameStore"
participant LLM as "llmService"
participant Provider as "LLM提供商"
UI->>Store : 触发模型配置/生成请求
Store->>LLM : 调用生成函数(开场/回合/结局/自定义)
LLM->>LLM : 构建系统提示词与请求体
LLM->>Provider : 发送HTTP请求(含超时/鉴权)
Provider-->>LLM : 返回JSON响应
LLM->>LLM : 解析/清洗响应(JSON片段)
LLM-->>Store : 返回标准化LLMResponsePayload
Store-->>UI : 更新状态(历史/选项/属性)
```

图表来源
- [llmService.ts:30-44](file://src/services/llmService.ts#L30-L44)
- [llmService.ts:46-123](file://src/services/llmService.ts#L46-L123)
- [llmService.ts:235-283](file://src/services/llmService.ts#L235-L283)
- [llmService.ts:285-349](file://src/services/llmService.ts#L285-L349)
- [llmService.ts:407-475](file://src/services/llmService.ts#L407-L475)

## 详细组件分析

### 统一LLM接口与API规范
- 统一请求封装
  - 超时控制：基于提供商与阶段（开场/回合/结局/自定义/天赋）设置不同超时阈值，避免长时间等待。
  - 请求体差异：本地Ollama使用base_url与options；云端DeepSeek/Minimax使用baseUrl与Authorization头。
  - 响应解析：统一从message或choices[0].message提取内容，兼容不同提供商返回结构。
- 请求格式
  - 通用字段：model、messages、stream=false、temperature按提供商与模式调整。
  - Ollama特有：options.temperature、options.num_predict、base_url。
  - DeepSeek特有：max_tokens、response_format=json_object（当需要JSON输出时）。
  - Minimax特有：温度值偏保守（1.0）。
- 响应结构
  - 标准化LLMResponsePayload：包含story_text、random_event、score_changes、breakthrough_flags、is_dead_end、next_options。
  - next_options兼容：支持字符串或对象两种形式，自动归一化为{text, impact?}。
- 错误处理
  - HTTP非OK直接返回null；异常捕获后降级为空结果，保证UI稳定。
  - 会话隔离：使用sessionId避免并发请求导致的过期回调污染状态。

章节来源
- [llmService.ts:11-20](file://src/services/llmService.ts#L11-L20)
- [llmService.ts:30-44](file://src/services/llmService.ts#L30-L44)
- [llmService.ts:26-28](file://src/services/llmService.ts#L26-L28)
- [llmService.ts:83-97](file://src/services/llmService.ts#L83-L97)
- [llmService.ts:249-263](file://src/services/llmService.ts#L249-L263)
- [llmService.ts:56-57](file://src/services/llmService.ts#L56-L57)
- [llmService.ts:226-233](file://src/services/llmService.ts#L226-L233)

### 故事生成算法流程
- 开场生成（generateOpening）
  - 构建系统提示词：包含角色信息、世界基调、叙事风格与长度约束。
  - 发送请求并解析：统一超时与响应解析，返回标准化结果。
- 回合推进（sendToLLM）
  - 动态构建提示词：包含系统提示词、当前状态、历史对话与用户输入。
  - 生成选项：强制至少包含一个利用天赋的选项，体现玩法闭环。
- 结局生成（generateEnding）
  - 基于最终属性与天赋总结玩家旅程，输出标题与评论。
- 自定义世界解析（parseCustomWorld）
  - 将用户输入的主题转化为标准的世界配置（标题、主题、属性、天赋池）。
- 天赋生成（generateMoreTalents）
  - 基于当前世界背景生成新天赋，返回标准化列表。

```mermaid
flowchart TD
Start(["开始"]) --> BuildPrompt["构建系统提示词<br/>+ 当前状态/历史/输入"]
BuildPrompt --> SendReq["发送LLM请求<br/>统一超时/鉴权"]
SendReq --> ParseResp["解析响应<br/>清洗JSON片段/归一化选项"]
ParseResp --> Validate{"校验结构完整?"}
Validate --> |否| Fallback["降级为空结果/默认选项"]
Validate --> |是| Apply["应用结果<br/>更新历史/属性/选项"]
Apply --> NextStage{"是否到达终点?"}
NextStage --> |是| Ending["生成结局"]
NextStage --> |否| Loop["等待用户选择/继续回合"]
Ending --> End(["结束"])
Fallback --> End
```

图表来源
- [llmService.ts:125-168](file://src/services/llmService.ts#L125-L168)
- [llmService.ts:170-193](file://src/services/llmService.ts#L170-L193)
- [llmService.ts:235-283](file://src/services/llmService.ts#L235-L283)
- [llmService.ts:285-349](file://src/services/llmService.ts#L285-L349)
- [llmService.ts:407-475](file://src/services/llmService.ts#L407-L475)

章节来源
- [llmService.ts:46-123](file://src/services/llmService.ts#L46-L123)
- [llmService.ts:125-193](file://src/services/llmService.ts#L125-L193)
- [llmService.ts:235-283](file://src/services/llmService.ts#L235-L283)
- [llmService.ts:285-349](file://src/services/llmService.ts#L285-L349)
- [llmService.ts:407-475](file://src/services/llmService.ts#L407-L475)

### API接口规范
- 统一端点与鉴权
  - Ollama：本地代理路径/api/chat，支持base_url与options。
  - DeepSeek/Minimax：云API路径/chat/completions，Authorization: Bearer {apiKey}。
- 请求体字段
  - model: 模型名称
  - messages: 数组，首条为用户输入
  - stream: false
  - temperature: 根据提供商与模式调整
  - Ollama: options.{temperature,num_predict}
  - DeepSeek: max_tokens、response_format=json_object（必要时）
  - Minimax: 温度偏保守
- 响应体字段
  - 必须包含：story_text、random_event(triggered,event_desc)、score_changes、breakthrough_flags、is_dead_end、next_options（最多3项）

章节来源
- [llmService.ts:83-107](file://src/services/llmService.ts#L83-L107)
- [llmService.ts:249-267](file://src/services/llmService.ts#L249-L267)
- [llmService.ts:285-327](file://src/services/llmService.ts#L285-L327)
- [llmService.ts:407-432](file://src/services/llmService.ts#L407-L432)
- [types/index.ts:56-69](file://src/types/index.ts#L56-L69)

### 不同LLM提供商特点与适用场景
- Ollama（本地）
  - 特点：无需网络、低延迟、可控性强；适合离线/隐私优先场景。
  - 适用：开发调试、本地部署、对延迟敏感的快速迭代。
- DeepSeek（云端）
  - 特点：推理能力强、支持JSON输出；可通过thinkEnabled开启深度推理。
  - 适用：追求质量与稳定性、需要更强逻辑能力的场景。
- Minimax（云端）
  - 特点：温度偏保守，适合稳定输出；内置示例API Key便于快速体验。
  - 适用：对输出稳定性要求高、快速验证的场景。

章节来源
- [useGameStore.ts:23-50](file://src/store/useGameStore.ts#L23-L50)
- [SetupView.tsx:630-642](file://src/components/SetupView.tsx#L630-L642)

### 错误处理与重试机制
- 超时与中断：AbortController在指定时间内中断请求，避免阻塞。
- HTTP状态处理：非OK直接返回null，避免UI崩溃。
- 降级策略：开场/回合/结局生成失败时提供默认文本与选项。
- 会话隔离：sessionId检测过期请求，避免并发回调污染状态。
- 重试建议：可在UI层对连续失败的回合进行有限重试（例如最多2次），并在重试前检查网络状态与API Key有效性。

章节来源
- [llmService.ts:30-44](file://src/services/llmService.ts#L30-L44)
- [llmService.ts:109-122](file://src/services/llmService.ts#L109-L122)
- [llmService.ts:269-282](file://src/services/llmService.ts#L269-L282)
- [llmService.ts:333-348](file://src/services/llmService.ts#L333-L348)
- [App.tsx:128-131](file://src/App.tsx#L128-L131)

### API密钥管理与安全
- 密钥存储：UI提供密码输入框，支持在store中持久化（注意生产环境建议加密存储与后端代理）。
- 请求头：仅在存在apiKey时添加Authorization头。
- 本地代理：Ollama通过本地/api路由访问，避免泄露外部地址。
- 安全建议：生产环境建议通过后端代理转发请求，前端仅传递最小必要参数；对敏感字段进行脱敏显示。

章节来源
- [GameplayView.tsx:769-792](file://src/components/GameplayView.tsx#L769-L792)
- [SetupView.tsx:592-615](file://src/components/SetupView.tsx#L592-L615)
- [llmService.ts:105-107](file://src/services/llmService.ts#L105-L107)

### 调试与监控
- 日志：UI层在生成失败时打印错误日志，便于定位问题。
- 会话ID：用于检测过期请求，避免状态污染。
- UI反馈：Loading状态、降级文本与默认选项，提升用户体验。
- 建议：在store中加入错误计数与最近错误码，便于统计与告警。

章节来源
- [App.tsx:154-167](file://src/App.tsx#L154-L167)
- [App.tsx:128-131](file://src/App.tsx#L128-L131)

### 扩展新LLM提供商的指导
- 接口适配
  - 在ModelProvider枚举中新增提供商标识。
  - 在getDefaultModelConfig中提供默认配置（baseUrl、apiKey、modelName等）。
  - 在llmService中扩展请求体构建逻辑（如新增options或headers）。
- 配置管理
  - 在UI组件中增加对应配置项（API Key/Base URL/Ollama URL等）。
  - 在store中提供切换与持久化逻辑。
- 测试与验证
  - 使用最小可用请求体验证连通性。
  - 对比不同提供商的响应结构，完善getResponseContent与parseLLMResponse。

章节来源
- [types/index.ts:3-13](file://src/types/index.ts#L3-L13)
- [useGameStore.ts:23-50](file://src/store/useGameStore.ts#L23-L50)
- [GameplayView.tsx:741-805](file://src/components/GameplayView.tsx#L741-L805)
- [SetupView.tsx:581-628](file://src/components/SetupView.tsx#L581-L628)

## 依赖分析
- 组件耦合
  - UI组件通过useGameStore与llmService解耦，便于替换LLM实现。
  - llmService依赖types与worldConfigs，确保类型安全与世界配置一致性。
- 外部依赖
  - React/Zustand用于UI与状态管理。
  - 无运行时LLM SDK依赖，直接使用fetch与JSON。

```mermaid
graph LR
UI["UI组件"] --> Store["useGameStore"]
Store --> LLM["llmService"]
LLM --> Types["types/index.ts"]
LLM --> World["worldConfigs.ts"]
Store --> Types
UI --> Types
```

图表来源
- [useGameStore.ts:1-305](file://src/store/useGameStore.ts#L1-L305)
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)
- [types/index.ts:1-95](file://src/types/index.ts#L1-L95)
- [worldConfigs.ts:1-572](file://src/worldConfigs.ts#L1-L572)

章节来源
- [useGameStore.ts:1-305](file://src/store/useGameStore.ts#L1-L305)
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)
- [types/index.ts:1-95](file://src/types/index.ts#L1-L95)
- [worldConfigs.ts:1-572](file://src/worldConfigs.ts#L1-L572)

## 性能考量
- 超时策略：不同阶段设置差异化超时，避免长尾请求拖慢UI。
- 输出长度控制：通过max_tokens/num_predict限制生成长度，平衡质量与速度。
- 温度与模式：Minimax温度较低，DeepSeek可开启深度推理；根据场景选择合适模式。
- 本地优先：Ollama本地推理可显著降低延迟，适合高频回合。
- 缓存与复用：对相同提示词可考虑前端缓存（需注意隐私与上下文变化）。

## 故障排查指南
- 无法连接LLM
  - 检查Ollama服务是否运行与base_url是否正确。
  - 检查API Key与Base URL是否填写，Authorization头是否添加。
- 响应为空或解析失败
  - 查看响应体是否包含JSON片段，确认parseLLMResponse的清洗逻辑是否命中。
  - 检查提供商是否支持所需特性（如DeepSeek的JSON输出）。
- 生成质量不佳
  - 调整temperature与max_tokens。
  - 检查系统提示词是否完整，世界配置与角色信息是否正确。
- 并发问题
  - 确认sessionId是否一致，避免过期回调覆盖当前状态。

章节来源
- [llmService.ts:30-44](file://src/services/llmService.ts#L30-L44)
- [llmService.ts:226-233](file://src/services/llmService.ts#L226-L233)
- [App.tsx:128-131](file://src/App.tsx#L128-L131)

## 结论
本LLM服务集成通过统一接口屏蔽了本地与云端提供商的差异，配合严格的超时与降级策略，实现了稳定、可扩展的交互式叙事体验。通过清晰的类型系统与世界配置，项目具备良好的可维护性与扩展性。建议在生产环境引入后端代理与更完善的错误监控体系，以进一步提升安全性与可观测性。

## 附录

### API调用示例与参数配置
- 开场生成
  - 方法：POST /api/chat 或 /chat/completions
  - 关键参数：model、messages、stream=false、temperature、max_tokens/options
  - 示例路径：[llmService.ts:83-107](file://src/services/llmService.ts#L83-L107)
- 回合推进
  - 方法：POST /api/chat 或 /chat/completions
  - 关键参数：model、messages、stream=false、temperature、max_tokens/options
  - 示例路径：[llmService.ts:249-267](file://src/services/llmService.ts#L249-L267)
- 结局生成
  - 方法：POST /api/chat 或 /chat/completions
  - 关键参数：model、messages、stream=false、temperature
  - 示例路径：[llmService.ts:317-327](file://src/services/llmService.ts#L317-L327)
- 自定义世界解析
  - 方法：POST /api/chat 或 /chat/completions
  - 关键参数：model、messages、stream=false
  - 示例路径：[llmService.ts:423-432](file://src/services/llmService.ts#L423-L432)

### 数据模型与类型
```mermaid
erDiagram
MODEL_CONFIG {
enum provider
string modelName
string apiKey
string baseUrl
boolean thinkEnabled
number thinkLevel
enum narrativeLength
}
GAME_SETUP {
string playerName
string playerClass
string playerBio
enum worldType
string age
string gender
string personality
string origin
}
DYNAMIC_ATTRIBUTE {
string id
number value
}
CUSTOM_WORLD_TALENT {
string id
string name
string desc
string icon
enum rarity
}
CUSTOM_WORLD_ATTRIBUTE {
string id
string name
string icon
number max
string color
}
CUSTOM_WORLD_CONFIG {
string id
string title
string theme
}
LLM_RESPONSE_PAYLOAD {
string story_text
boolean random_event_triggered
string random_event_event_desc
map score_changes
map breakthrough_flags
boolean is_dead_end
array next_options_text_impact
}
```

图表来源
- [types/index.ts:5-13](file://src/types/index.ts#L5-L13)
- [types/index.ts:73-82](file://src/types/index.ts#L73-L82)
- [types/index.ts:20-23](file://src/types/index.ts#L20-L23)
- [types/index.ts:27-33](file://src/types/index.ts#L27-L33)
- [types/index.ts:35-41](file://src/types/index.ts#L35-L41)
- [types/index.ts:43-54](file://src/types/index.ts#L43-L54)
- [types/index.ts:56-69](file://src/types/index.ts#L56-L69)