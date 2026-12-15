-- lua55-debug 与 LuaJVM 共用的边界条件
assert(tonumber("１２３") == nil and tonumber("１２３", 10) == nil)
do
  local data = {1, 2, 3}
  local mt = {__index=data, __newindex=data, __eq=function() return true end}
  local a, b = setmetatable({}, mt), setmetatable({}, mt)
  table.move(a, 1, 2, 2, b)
  assert(table.concat(data, ",") == "1,1,2")
  local calls = 0
  local rem = setmetatable({11, 22}, {__len=function() calls = calls + 1 return calls end})
  assert(table.remove(rem, nil) == 11 and calls == 1)
  local function deep(n) if n == 0 then return 77 end return 0 + deep(n - 1) end
  local t = setmetatable({}, {__index=function() return deep(150) end})
  assert(table.unpack(t, 1, 1) == 77 and table.unpack(t, "1", 1) == 77)
end
do
  local function number(text, expected, rest)
    local f <close> = assert(io.tmpfile())
    assert(f:write(text) and f:seek("set"))
    assert(f:read("n") == expected and f:read("a") == rest)
  end
  number("1e+Z", nil, "Z")
  number("0x1p-Z", nil, "Z")
  number("0x.8", 0.5, "")
  number("0x.8 ", 0.5, " ")
  number("123!" .. string.rep("x", 2048), 123, "!" .. string.rep("x", 2048))
  number(string.rep("2", 201), nil, "2")
  local f <close> = assert(io.tmpfile())
  assert(f:write("1!") and f:seek("set"))
  assert(not pcall(f.read, f, "1") and not pcall(f.read, f, nil))
  assert(f:read("*number") == 1 and f:read("*line") == "!")
end
do
  local values = {"first", "second"}
  local obj = assert(io.tmpfile())
  local original = debug.getmetatable(obj)
  debug.setmetatable(obj, {__index = values})
  local result = {}
  local ok, err = pcall(function()
    for k, v in ipairs(obj) do result[k] = v end
  end)
  debug.setmetatable(obj, original)
  obj:close()
  assert(ok, err)
  assert(table.concat(result, ",") == "first,second")
end

assert(not pcall(string.unpack, "B", "A", 4294967297))
assert(string.unpack("B", "A", 0) == 65)
assert(string.unpack("B", "A", -999) == 65)
assert(select("#count", 1, 2) == 2)
assert(select("#", select(4294967297.0, 1, 2)) == 0)
do
  local file = assert(io.tmpfile())
  local ok, pos = pcall(file.seek, file, "set", 4294967297)
  file:close()
  assert(not ok or pos == nil or pos == 4294967297, "wrapped seek")
end
local i, f = 9007199254740993, 9007199254740992.0
assert(i ~= f and not rawequal(i, f) and not rawequal(f, i))
assert(not rawequal(math.maxinteger, 2.0^63))
assert(rawequal(math.mininteger, -(2.0^63)))

do
  local s = 100
  for i = 1, 3 do s = s + i end
  assert(s == 106)
  local fractional = 1.5
  for i = 1, 2 do fractional = fractional + i end
  assert(fractional == 4.5)
  local untouched, total = 123, 0
  for i = 0, 2 do
    if i > 5 then untouched = 42 end
    if i then total = total + 1 end
    total = total + 1
  end
  assert(untouched == 123 and total == 6)
end

do
  local sum = 0
  for _, v in next, {1, 2, 3}, 1 do sum = sum + v end
  assert(sum == 5)
  local s = 42
  for _, v in pairs({}) do s = 7 end
  assert(s == 42)
  local seq = {1,2,3,4,5,6,7,8}
  local it = ipairs(seq)
  for _, v in it, seq, -1 do sum = sum + v end
  assert(sum == 5)
  local ok, err = pcall(function()
    local x, y = -1, 0
    for _, v in pairs({7}) do x = x + 1 y = 10 // x end
  end)
  assert(not ok and err:find("divide by zero"))
  local out = {}
  for k, v, extra in pairs({7,8}) do
    out[k] = type(extra)
    extra = 42
  end
  assert(table.concat(out, ",") == "nil,nil")
end

do
  local k = 4294967297
  local t = {[1] = "wrong", [k] = "right"}
  local moved = table.move(t, k, k, 1, {})
  assert(moved[1] == "right" and table.unpack(t, k, k) == "right")
  assert(table.concat(t, "", k, k) == "right")
  table.move({"a","b"}, 1, 2, 2147483647, moved)
  assert(moved[2147483648] == "b" and moved[-2147483648] == nil)
  assert(not pcall(table.move, {}, 1.5, 2, 1))
  assert(not pcall(table.unpack, {1}, 1.5, 1))
  local calls = 0
  local seq = setmetatable({"x"}, {__len = function() calls = calls + 1 return 1 end})
  table.unpack(seq, 1, 1)
  table.concat(seq, "", 1, 1)
  assert(calls == 2)
end

assert(not pcall(string.unpack, "<s8", string.pack("<I8", 4294967297) .. "x"))
do
  local ok, err = pcall(string.unpack, "I4", "x")
  assert(not ok and err:find("bad argument #2") and err:find("data string too short"))
  ok, err = pcall(string.unpack, "B", "A", 3)
  assert(not ok and err:find("bad argument #3") and err:find("initial position out of string"))
end
assert(not pcall(tonumber, 12, 10))
assert(not pcall(tonumber, "1", 4294967306))
assert(tonumber("0x10", 16) == nil and tonumber("0x10") == 16)
assert(tonumber(string.char(1) .. "2") == nil)
assert(tonumber("0x1.8p-1075") == 0x1p-1074)
assert(tonumber("0x0p1024") == 0)
local longHex = "0x1." .. string.rep("0", 300) .. "p0"
assert(assert(load("return " .. longHex))() == 1 and tonumber(longHex) == 1)
assert(load("return 1", "x", "") == nil)
assert(load(string.dump(function() end), "x", "") == nil)
assert(not pcall(getmetatable) and not pcall(debug.getmetatable))
assert(not pcall(setmetatable, {}) and not pcall(debug.setmetatable, {}))
do
  local t, f = {}, function() end
  debug.setmetatable(f, t)
  local same = getmetatable(print) == t and debug.getmetatable(f) == t
  debug.setmetatable(f, nil)
  assert(same)
  local w = setmetatable({}, {__mode = "v"})
  local function seed()
    local value = {}
    debug.setmetatable(false, {hold = value})
    w[1] = value
  end
  seed()
  collectgarbage()
  collectgarbage()
  same = w[1] == debug.getmetatable(false).hold
  debug.setmetatable(false, nil)
  assert(same)
end

assert(select("#", utf8.len("abc")) == 1)
assert(not pcall(utf8.len, nil))
assert(select("#", utf8.len(string.char(255))) == 2)
do
  local f = assert(io.tmpfile())
  f:write("abc")
  f:seek("set")
  local result = table.pack(f:read("n", "a"))
  local tail = f:read("a")
  local ok = pcall(f.seek, f, "bad", 0)
  f:close()
  assert(result.n == 1 and result[1] == nil and tail == "abc")
  assert(not ok)
end

do
  math.randomseed(123, 4)
  local a, b = math.random(0), math.random(0)
  math.randomseed(123, 4)
  assert(math.random(0.0) == a and math.random(0) == b)
  math.randomseed(123, 4)
  assert(not pcall(math.random, -1))
  assert(math.random(0) == b)
  assert(math.type(math.modf(1.5)) == "integer")
  assert(not pcall(math.randomseed, nil))
end
