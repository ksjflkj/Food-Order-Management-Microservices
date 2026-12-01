import { throttle } from './throttle'
import { lazy } from './lazy'

export default {
  install(app) {
    app.directive('throttle', throttle)
    app.directive('lazy', lazy)
  }
}
