-- luajvm_tests/04_collection.lua
-- Java 集合互操作：数组/List/Map 索引、#、泛型 for、astable 浅/深转换
local ArrayList = luajava.bindClass("java.util.ArrayList")
local list = luajava.newInstance("java.util.ArrayList")
list.add(10); list.add(20); list.add(30)
-- astable 转换 List → Lua 式访问
local t = luajava.astable(list)
assert(#t == 3, "list #")
assert(t[1] == 10 and t[3] == 30, "list index")
-- pairs（PairsFn 支持 __pairs 元方法；Lua 5.5 泛型 for 对非函数值直接当迭代器调用是 C 行为）
local n = 0
for i, v in pairs(t) do n = n + 1 end
assert(n == 3, "pairs count")
-- 数组（newArray）索引/写入/#（Java 数组从 0 开始）
local arr = luajava.newArray(luajava.bindClass("java.lang.Integer").TYPE, 3)
arr[0] = 7
arr[1] = 8
assert(arr[0] == 7 and arr[1] == 8, "array write/read")
assert(#arr == 3, "array #")
-- Map 索引
local HashMap = luajava.bindClass("java.util.HashMap")
local map = luajava.newInstance("java.util.HashMap")
map.put("k", "v")
local mt = luajava.astable(map)
assert(mt["k"] == "v", "map index")
local Collections = luajava.bindClass("java.util.Collections")
local LinkedHashMap = luajava.bindClass("java.util.LinkedHashMap")
local ignored = LinkedHashMap.missing
local m = LinkedHashMap()
m.k = 42
m[""] = 8
assert(m:get("k") == 42 and m:get("") == 8 and m:size() == 2, "class before instance")
assert(HashMap.missing == nil and map:get("k") == "v", "instance before class")
local function checkPairs(value, count)
  local visited = {}
  local seen = 0
  for k, v in pairs(value) do
    seen = seen + 1
    assert(seen <= count and not visited[k] and value[k] == v, "pairs key mismatch")
    visited[k] = true
  end
  assert(seen == count, "pairs count " .. seen)
end
checkPairs(Collections.singletonMap("k", 77), 1)
checkPairs(LinkedHashMap({a=1, b=2}), 2)
checkPairs(m, 2)
checkPairs(arr, 3)
checkPairs(list, 3)
local returned = ArrayList({"x", "y"})
checkPairs(returned, 2)
local iterated = {}
for i, v in ipairs(returned) do iterated[i] = v end
assert(table.concat(iterated) == "xy", "ipairs over Java list")
local function checkIPairs(value, first, count)
  local seen = 0
  for k, v in ipairs(value) do
    assert(k == first + seen and v == value[k], "ipairs index mismatch")
    seen = seen + 1
  end
  assert(seen == count, "ipairs count " .. seen)
end
checkIPairs(arr, 0, 3)
checkIPairs(list, 0, 3)
checkIPairs(returned, 1, 2)
local function bounds(value, first)
  local original = value[first]
  for _, offset in ipairs({4294967296, -4294967296}) do
    local index = first + offset
    local ok, result = pcall(function() return value[index] end)
    assert(not ok or result == nil, "wrapped read")
    assert(not pcall(function() value[index] = 99 end), "wrapped write")
    assert(value[first] == original, "overwrote first element")
  end
end
bounds(arr, 0)
bounds(list, 0)
bounds(returned, 1)
assert(not pcall(luajava.newArray, int, 4294967297), "wrapped newArray length")
assert(not pcall(function() return int[4294967297] end), "wrapped array length")
local nested = ArrayList()
nested:add(returned)
local shallow = luajava.astable(nested, false)
assert(type(shallow[1]) == "userdata" and shallow[1][1] == "x", "shallow astable")
nested:add(returned)
nested:add(nested)
local deep = luajava.astable(nested, true)
assert(deep[1][2] == "y" and deep[1] == deep[2] and deep[3] == deep, "deep astable")
local nullable = luajava.newArray(luajava.bindClass("java.lang.String"), 3)
nullable[1] = "b"
local converted = luajava.astable(nullable, true)
assert(converted[1] == nil and converted[2] == "b", "null elements")
local set = Collections.unmodifiableSet({"a", "a", "b"})
assert(set:size() == 2 and set:contains("b"), "Set conversion")
local sorted = Collections.unmodifiableSortedMap({a=4, b=5})
assert(sorted.a == 4 and sorted:firstKey() == "a", "SortedMap conversion")
do
  local m = luajava.bindClass("java.util.LinkedHashMap")()
  m:put(long(1), "long")
  m:put(int(1), "int")
  local n = 0
  for k, v in pairs(m) do
    assert(m[k] == v)
    n = n + 1
  end
  assert(n == 2)
  local t = luajava.astable(m)
  assert(t[1] == "int" and t[long(1)] == "long")
end
print("04_collection OK")
