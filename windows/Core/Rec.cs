using System.Text;
using System.Text.Json;

namespace Calender.Core;

/// <summary>파일에 적힌 기록 하나. 모르는 필드까지 그대로 들고 다니며, 만든 뒤에는 바꾸지 않는다.</summary>
public sealed class Rec : IEquatable<Rec>
{
    public static readonly JsonElement Null = JsonDocument.Parse("null").RootElement;
    private readonly Dictionary<string, JsonElement> fields;

    public Rec(IEnumerable<KeyValuePair<string, JsonElement>> source)
    {
        fields = [];
        foreach (var (k, v) in source) fields[k] = v;
    }

    public static Rec From(JsonElement e) => new(e.EnumerateObject().Select(p => KeyValuePair.Create(p.Name, p.Value.Clone())));
    public static Rec Parse(string json) { using var d = JsonDocument.Parse(json); return From(d.RootElement); }

    public IEnumerable<KeyValuePair<string, JsonElement>> Fields => fields;
    public IEnumerable<string> Keys => fields.Keys;
    public bool Has(string key) => fields.ContainsKey(key);
    public JsonElement? Get(string key) => fields.TryGetValue(key, out var v) ? v : null;
    public string? Str(string key) => Get(key) is { ValueKind: JsonValueKind.String } v ? v.GetString() : null;
    public bool Flag(string key) => Get(key) is { ValueKind: JsonValueKind.True };

    public string Id => Str("id")!;
    public string Updated => Str("updatedAt")!;
    public bool Deleted => Flag("deleted");

    public Rec With(string key, JsonElement value) { var r = new Rec(fields); r.fields[key] = value; return r; }
    public Rec With(string key, string? value) => With(key, value is null ? Null : JsonSerializer.SerializeToElement(value));
    public Rec With(string key, bool value) => With(key, JsonSerializer.SerializeToElement(value));
    public Rec Without(string key) => new(fields.Where(f => f.Key != key));

    /// <summary>내용 비교에서 updatedAt과 movedTo는 뺀다.</summary>
    public bool Same(Rec other) => Without("updatedAt").Without("movedTo").Equals(other.Without("updatedAt").Without("movedTo"));

    public bool Equals(Rec? other) => other is not null && fields.Count == other.fields.Count
        && fields.All(f => other.fields.TryGetValue(f.Key, out var v) && JsonElement.DeepEquals(f.Value, v));
    public override bool Equals(object? obj) => Equals(obj as Rec);
    public override int GetHashCode() => Str("id")?.GetHashCode() ?? 0;

    /// <summary>끝까지 같은 값일 때 순서를 정하는 용도.</summary>
    public string Canon()
    {
        var o = new StringBuilder();
        Json.Canon(fields, o);
        return o.ToString();
    }

    public string ToJson() => JsonSerializer.Serialize(fields);
}

public static class Json
{
    public static void Quote(string text, StringBuilder o)
    {
        o.Append('"');
        foreach (var c in text)
        {
            switch (c)
            {
                case '"': o.Append("\\\""); break;
                case '\\': o.Append(@"\\"); break;
                case '\n': o.Append(@"\n"); break;
                case '\r': o.Append(@"\r"); break;
                case '\t': o.Append(@"\t"); break;
                case '\b': o.Append(@"\b"); break;
                case '\f': o.Append(@"\f"); break;
                default: if (c < ' ') o.Append(@"\u").Append(((int)c).ToString("x4")); else o.Append(c); break;
            }
        }
        o.Append('"');
    }

    public static void Canon(IEnumerable<KeyValuePair<string, JsonElement>> fields, StringBuilder o)
    {
        o.Append('{');
        var first = true;
        foreach (var (k, v) in fields.OrderBy(f => f.Key, StringComparer.Ordinal))
        {
            if (!first) o.Append(", ");
            first = false;
            Quote(k, o); o.Append(": "); Canon(v, o);
        }
        o.Append('}');
    }

    private static void Canon(JsonElement e, StringBuilder o)
    {
        switch (e.ValueKind)
        {
            case JsonValueKind.Object: Canon(e.EnumerateObject().Select(p => KeyValuePair.Create(p.Name, p.Value)), o); break;
            case JsonValueKind.Array:
                o.Append('[');
                var first = true;
                foreach (var v in e.EnumerateArray()) { if (!first) o.Append(", "); first = false; Canon(v, o); }
                o.Append(']');
                break;
            case JsonValueKind.String: Quote(e.GetString()!, o); break;
            default: o.Append(e.GetRawText()); break;
        }
    }

    private static void Line(int depth, StringBuilder o) => o.Append('\n').Append(' ', depth * 2);

    /// <summary>들여쓰기 2칸. 두 앱과 참조 구현의 출력이 바이트까지 같아야 한다.</summary>
    public static void Write(IReadOnlyList<KeyValuePair<string, Action<int>>> fields, int depth, StringBuilder o)
    {
        if (fields.Count == 0) { o.Append("{}"); return; }
        o.Append('{');
        for (var i = 0; i < fields.Count; i++)
        {
            if (i > 0) o.Append(',');
            Line(depth + 1, o); Quote(fields[i].Key, o); o.Append(": "); fields[i].Value(depth + 1);
        }
        Line(depth, o); o.Append('}');
    }

    public static void WriteArray(IReadOnlyList<Action<int>> items, int depth, StringBuilder o)
    {
        if (items.Count == 0) { o.Append("[]"); return; }
        o.Append('[');
        for (var i = 0; i < items.Count; i++) { if (i > 0) o.Append(','); Line(depth + 1, o); items[i](depth + 1); }
        Line(depth, o); o.Append(']');
    }

    public static void Write(JsonElement e, int depth, StringBuilder o)
    {
        switch (e.ValueKind)
        {
            case JsonValueKind.Object: Write(e.EnumerateObject().Select(p => KeyValuePair.Create<string, Action<int>>(p.Name, d => Write(p.Value, d, o))).ToList(), depth, o); break;
            case JsonValueKind.Array: WriteArray(e.EnumerateArray().Select(v => (Action<int>)(d => Write(v, d, o))).ToList(), depth, o); break;
            case JsonValueKind.String: Quote(e.GetString()!, o); break;
            default: o.Append(e.GetRawText()); break;
        }
    }
}
