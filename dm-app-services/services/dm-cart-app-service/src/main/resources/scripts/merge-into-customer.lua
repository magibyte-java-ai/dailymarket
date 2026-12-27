-- Step 2 of the guest → customer merge (Redis Cluster safe: one key per script). Mirrors CartMerger.java.
-- KEYS[1] = cart:{c-<customerId>}
-- ARGV[1] = guest cart id, ARGV[2] = max quantity per line, ARGV[3] = customer cart TTL (s), ARGV[4] = customerId,
-- ARGV[5] = now (ISO-8601), ARGV[6..] = the guest cart's field/value pairs (from claim-guest-cart.lua)
-- Idempotent: field "__merged:<guestId>" records that this guest cart was merged, so a retry after a crash between
-- this step and the guest cart's deletion merges nothing twice. Returns the number of lines merged, or -1 if done before.
-- Rules: same line key → quantities added (capped); new lines copied; the customer's coupon wins (the guest's is kept
-- if the customer has none); a customer cart without meta takes the guest's, owned by the customer.
local marker = '__merged:' .. ARGV[1]
if redis.call('HEXISTS', KEYS[1], marker) == 1 then return -1 end
local maxQty = tonumber(ARGV[2])
local merged = 0
local guestMeta = nil
for i = 6, #ARGV, 2 do
  local field, value = ARGV[i], ARGV[i + 1]
  if field == 'meta' then
    guestMeta = value
  elseif string.sub(field, 1, 2) ~= '__' then
    merged = merged + 1
    local mine = redis.call('HGET', KEYS[1], field)
    if mine then
      local a = cjson.decode(mine)
      local b = cjson.decode(value)
      a['qty'] = math.min(maxQty, (tonumber(a['qty']) or 0) + (tonumber(b['qty']) or 0))
      redis.call('HSET', KEYS[1], field, cjson.encode(a))
    else
      local b = cjson.decode(value)
      b['qty'] = math.min(maxQty, tonumber(b['qty']) or 1)
      redis.call('HSET', KEYS[1], field, cjson.encode(b))
    end
  end
end
local customerMeta = redis.call('HGET', KEYS[1], 'meta')
local meta
if customerMeta then
  meta = cjson.decode(customerMeta)
  if guestMeta and (meta['couponCode'] == nil or meta['couponCode'] == cjson.null) then
    local gm = cjson.decode(guestMeta)
    if gm['couponCode'] ~= nil and gm['couponCode'] ~= cjson.null then meta['couponCode'] = gm['couponCode'] end
  end
elseif guestMeta then
  meta = cjson.decode(guestMeta)
else
  meta = {}
end
meta['customerId'] = tonumber(ARGV[4])
meta['updatedAt'] = ARGV[5]
redis.call('HSET', KEYS[1], 'meta', cjson.encode(meta))
redis.call('HSET', KEYS[1], marker, ARGV[5])
redis.call('EXPIRE', KEYS[1], tonumber(ARGV[3]))
return merged
