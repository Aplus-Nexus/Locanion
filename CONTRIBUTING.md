# Contributing · 参与贡献

Thanks for helping! · 感谢参与！

## Reporting bugs · 反馈问题

Please include · 请附上:

- Phone model and OS version (e.g. Redmi K70 · HyperOS 2) · 机型与系统版本
- Locanion version (Settings → bottom) · Locanion 版本（设置页底部）
- A screenshot of the **Diagnostics** tab if the location drifts · 位置漂移时请附“诊断”页截图

## Pull requests

1. Fork and create a branch from `main`.
2. Keep the project clean: **no ads, analytics, trackers or proprietary SDKs**. 不接受任何广告、统计或闭源 SDK。
3. Never require root. 任何功能都不得依赖 Root。
4. Run `./gradlew testDebugUnitTest :app:assembleRelease` before opening the PR.
5. UI: minimal labels; let the layout explain. 界面保持简洁，不加多余说明文字。

## Releasing (maintainers)

```sh
git tag v1.2.3 && git push origin v1.2.3
```

The Release workflow signs the APK with the `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` secrets and publishes it.
