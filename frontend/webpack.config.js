const path = require("path");
const webpack = require("webpack");
const HtmlWebpackPlugin = require("html-webpack-plugin");
const { VueLoaderPlugin } = require("vue-loader");

module.exports = (_, argv) => {
  const isProd = argv.mode === "production";

  return {
    entry: path.resolve(__dirname, "src/main.ts"),
    output: {
      clean: true,
      filename: isProd ? "[name].[contenthash:8].js" : "[name].js",
      path: path.resolve(__dirname, "dist"),
      publicPath: "/"
    },
    resolve: {
      alias: {
        "@": path.resolve(__dirname, "src"),
        vue$: "vue/dist/vue.esm-bundler.js"
      },
      extensions: [".ts", ".tsx", ".js", ".vue", ".json"]
    },
    module: {
      rules: [
        {
          test: /\.vue$/,
          loader: "vue-loader"
        },
        {
          test: /\.tsx?$/,
          loader: "ts-loader",
          options: {
            appendTsSuffixTo: [/\.vue$/],
            transpileOnly: true
          },
          exclude: /node_modules/
        },
        {
          test: /\.css$/i,
          use: ["vue-style-loader", "css-loader", "postcss-loader"]
        },
        {
          test: /\.s[ac]ss$/i,
          use: ["vue-style-loader", "css-loader", "postcss-loader", "sass-loader"]
        },
        {
          test: /\.(png|jpe?g|gif|svg|webp|ttf|woff2?|eot)$/i,
          type: "asset"
        }
      ]
    },
    plugins: [
      new VueLoaderPlugin(),
      new webpack.DefinePlugin({
        __VUE_OPTIONS_API__: JSON.stringify(true),
        __VUE_PROD_DEVTOOLS__: JSON.stringify(false),
        __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: JSON.stringify(false)
      }),
      new HtmlWebpackPlugin({
        template: path.resolve(__dirname, "public/index.html"),
        cache: false
      })
    ],
    optimization: isProd
      ? {
        runtimeChunk: "single",
        splitChunks: {
          chunks: "all",
          maxSize: 220000,
          minSize: 20000,
          cacheGroups: {
            vendors: {
              test: /[\\/]node_modules[\\/]/,
              priority: -10,
              reuseExistingChunk: true
            }
          }
        }
      }
      : undefined,
    performance: isProd
      ? {
        hints: "warning",
        maxAssetSize: 400000,
        maxEntrypointSize: 250000
      }
      : false,
    devServer: {
      port: 5173,
      hot: true,
      historyApiFallback: true,
      proxy: [
        {
          context: ["/api"],
          target: "http://127.0.0.1:8081",
          changeOrigin: true
        },
        {
          context: ["/ws/tasks"],
          target: "ws://127.0.0.1:8081",
          ws: true,
          changeOrigin: true
        }
      ],
      headers: {
        "Cache-Control": "no-store"
      },
      static: [
        {
          directory: path.resolve(__dirname, "public"),
          publicPath: "/"
        },
        {
          directory: path.resolve(__dirname, "Potree", "Potree_1.8.2"),
          publicPath: "/potree"
        }
      ],
      client: {
        overlay: true
      }
    }
  };
};
