-- hello.lua —— luajvm 在 Android 上的最小示例，输出经 print 显示到屏幕

print(_VERSION)

-- Lua 调 Java：经 luajava 绑类，属性式读写走 getter/setter
local Build = luajava.bindClass("android.os.Build")
local String = luajava.bindClass("java.lang.String")
print("device:", Build.MODEL)
print("upper:", String.valueOf("hello luajvm"):upper())

-- 协程
local co = coroutine.create(function(a)
  local b = coroutine.yield(a + 1)
  return b * 2
end)
print("coroutine:", coroutine.resume(co, 1))
print("coroutine:", coroutine.resume(co, 10))
