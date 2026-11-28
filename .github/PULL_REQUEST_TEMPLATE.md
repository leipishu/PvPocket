## 做了什么

<!-- 一句话。改了什么，不是怎么改的。 -->

## 为什么

<!--
读代码看不出来的那部分：约束、取舍、被否掉的方案、踩到的版本差异。
这一节比上一节重要 —— 三个月后回来看的是这里。
-->

## 验证

<!-- 按改动范围勾，没跑到的写"未跑"并说明原因，不要留空。 -->

- [ ] `./gradlew buildAll`
- [ ] `cd legacy/1.20.1 && ./gradlew buildAll`（改动涉及 1.20.1 时）
- [ ] `./gradlew :<cell>:payloadCheck`（改动涉及 payload 时）
- [ ] `scripts/check-logic.sh`（1.20.1 用 `FABRIC_CELL=1.20.1-fabric FORGE_CELL=1.20.1-forge`）
- [ ] `python scripts/check-run-configs.py`（增删格子时）
- [ ] 手工跑过：<!-- 哪个格子、走到哪一步、看到了什么 -->

## 影响面

- [ ] 改了 `src/` —— 需要 `scripts/port/gen-all.sh` 重新生成十格
- [ ] 改了 `legacy/1.20.1/src` —— 只影响 1.20.1 两格
- [ ] 改了 payload —— 服务端与客户端必须同版本，旧客户端会连不上
- [ ] 改了 `.run/` 矩阵
- [ ] 改了资源或语言文件 —— 两份 lang 的键集合必须一致
