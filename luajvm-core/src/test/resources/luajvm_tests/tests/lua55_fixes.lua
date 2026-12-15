-- Lua 5.5.1 发布后的上游修复，期望值用对应源码的 lua55-debug 实测。
do
  local nan = 0 / 0
  local function iterations(initial, limit, step)
    local n = 0
    for i = initial, limit, step do
      n = n + 1
      assert(n <= 2, "unexpected numeric for iteration")
    end
    return n
  end
  for _, step in ipairs({1, -1}) do
    assert(iterations(1, nan, step) == 0)
    assert(iterations(1.0, nan, step) == 0)
    assert(iterations(nan, 1, step) == 0)
  end
  assert(iterations(2, 1, nan) == 0)
  assert(iterations(1, 5, nan) == 1)
  assert(iterations(math.maxinteger - 1, math.huge, 1) == 2)
  assert(iterations(math.mininteger + 1, -math.huge, -1) == 2)
end

do
  local function subzero(x) return x - 0 end
  assert(1 / subzero(-0.0) == -math.huge)
  assert(1 / (-0.0 - 0) == -math.huge)
  assert(1 / (-0.0 + 0) == math.huge)
  assert(math.type(subzero(1)) == "integer")
  local obj = setmetatable({}, {__sub = function(_, n) return n end})
  assert(subzero(obj) == 0)
end

do
  local function info() return debug.getinfo(1, "t") end
  local indirect = setmetatable({}, {__call = function() return info() end})
  local direct = setmetatable({}, {__call = info})
  local nested = setmetatable({}, {__call = direct})
  local function callNested() return nested() end
  local result = indirect()
  assert(result.istailcall and result.extraargs == 0)
  assert(direct().extraargs == 1)
  result = callNested()
  assert(result.istailcall and result.extraargs == 2)
end
