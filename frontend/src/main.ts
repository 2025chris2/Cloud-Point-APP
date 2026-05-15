import { createApp } from "vue";
import { createPinia } from "pinia";
import App from "./App.vue";
import "@/styles/tokens.css";
import "@/styles/base.css";

const app = createApp(App);
const pinia = createPinia();

app.use(pinia);

async function bootstrap(): Promise<void> {
  const [{ default: ElementPlus }] = await Promise.all([
    import(/* webpackChunkName: "element-plus" */ "element-plus"),
    import(/* webpackChunkName: "element-plus-style" */ "element-plus/dist/index.css")
  ]);
  app.use(ElementPlus);
  app.mount("#app");
}

void bootstrap();
